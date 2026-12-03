'use strict';
const $=s=>document.querySelector(s), main=$('#chatMessages'),sheet=$('#sheet');
const kinds={task:'待办',event:'日程',course:'课程',idea:'灵感',note:'笔记',habit:'习惯',checklist:'清单'};
const tabs={today:'今日',course:'日程',chat:'AI 对话',archive:'归档',settings:'设置'};
const esc=s=>String(s??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const btn=(label,action,id='',cls='link')=>`<button type="button" class="${cls}" data-a="${action}" data-id="${esc(id)}">${esc(label)}</button>`;
const box=html=>`<div class="card">${html}</div>`, empty=t=>`<p class="empty">${esc(t)}</p>`;
const pad=x=>String(x).padStart(2,'0'), ymd=d=>`${d.getFullYear()}-${pad(d.getMonth()+1)}-${pad(d.getDate())}`;
const day=(offset=0)=>{let d=new Date();d.setHours(0,0,0,0);d.setDate(d.getDate()+offset);return d};
const local=t=>{let d=new Date(t);return `${ymd(d)}T${pad(d.getHours())}:${pad(d.getMinutes())}`};
const stamp=t=>t?new Date(t).toLocaleString('zh-CN',{month:'numeric',day:'numeric',hour:'2-digit',minute:'2-digit',hour12:false}):'';
const plannedTime=i=>(i.kind==='task'||i.kind==='checklist')?(i.endAt||i.startAt):(i.startAt||i.endAt);
const moment=i=>Date.parse(plannedTime(i)||(i.planDate?i.planDate+'T00:00':''))||Number(i.due)||0;
// A timed event occupies [start, end). Deadlines and standalone reminders occupy one instant.
function agendaSpan(i){
 const first=moment(i);
 if(!first)return null;
 const end=i.kind==='event'&&i.startAt?Date.parse(i.endAt):0;
 return {first,last:end>first?end-1:first};
}
function nextMidnight(date){
 const next=new Date(date);
 next.setDate(next.getDate()+1);
 next.setHours(0,0,0,0);
 return next.getTime();
}
const overlaps=(span,start,end)=>span&&span.first<end&&span.last>=start;
const belongs=(i,d)=>overlaps(agendaSpan(i),d.getTime(),nextMidnight(d));
const todayKey=()=>ymd(day());
const habitDone=i=>(i.logs||[]).includes(todayKey());
const categories=()=>Array.from(new Set([...(S.categoryDefs||[]).map(c=>c.name),...S.items.map(i=>i.category)]));
const weekOf=(d,semester=S.options.semester)=>{const m=new Date(semester+'T00:00');const utc=x=>Date.UTC(x.getFullYear(),x.getMonth(),x.getDate());return Math.floor((utc(d)-utc(m)+((m.getDay()+6)%7)*86400000)/604800000)+1};
function courseOn(i,d){const w=weekOf(d);return i.kind==='course'&&!i.done&&Number(i.weekday||1)===(d.getDay()||7)&&w>=Number(i.firstWeek||1)&&w<=Number(i.lastWeek||16)&&(i.parity==='odd'?w%2===1:i.parity==='even'?w%2===0:true)}
let S={items:[],messages:[],drafts:[],options:{}},tab='today',terms='',cat='',tag='',type='',calendarMode='week',weekOffset=0,dayOffset=0,chatLimit=50,lastTheme,noticeTimer,submitSheet=null,replyTarget=0;
const nativeLessons=new Map();
const byId=id=>nativeLessons.get(id)||S.items.find(i=>i.id===Number(id));
function api(op,p={}){const result=JSON.parse(Device.call(op,JSON.stringify(p)));if(result.error)throw Error(result.error);return result.value}
function notify(t){const host=sheet.open?sheet:document.body;host.append($('#toast'));$('#toast').textContent=t;$('#toast').classList.add('show');clearTimeout(noticeTimer);noticeTimer=setTimeout(()=>$('#toast').classList.remove('show'),2500)}
let batchRequested=false;
let chatThrough=null;
function refresh(){try{
 const previous=S, next=api('state',{count:chatLimit,through:chatThrough??undefined,itemRevision:S.itemRevision});
 next.items??=previous.items;lastOverview=null;lastAgendaWeek=null;S=next;for(const d of S.drafts)d.item=JSON.parse(d.payload);draw();
 if(previous.busy&&!S.busy){
   const showBatch=batchRequested||S.options.reviewMode==='batch';batchRequested=false;
   if(showBatch&&tab==='chat'&&!sheet.open&&S.drafts.length>previous.drafts.length)batchPanel();
 }
}catch(e){notify(e.message)}}
function mutate(op,p,message){api(op,p);refresh();if(message)notify(message)}
function nav(t){
 const previous=tab;
 if(t!=='course')agendaSchedule='';
 tab=t;
 draw(t==='chat');
 const active=document.querySelector('.view.active');
 if(active){
   if(previous!==tab){
     const order=Object.keys(tabs);
     active.dataset.arrive=order.indexOf(tab)>order.indexOf(previous)?'forward':'back';
   }
   if(tab!=='chat' && (tab!=='archive'||tab===previous))active.scrollTop=0;
 }
}
function modal(title,body,foot,save){
 const replacing=sheet.open;
 $('#sheetTitle').textContent=title;
 $('#sheetBody').innerHTML=body;
 $('#sheetFoot').innerHTML=foot||'';
 closeChoice();
 prepareSheetChoices();
 submitSheet=save||null;
 if(replacing)sheet.querySelector('.sheet-handle').focus({preventScroll:true});
 else {sheet.inert=false;sheet.showModal();}
 sheet.scrollTop=0;
}
function closeSheet(){
 closeChoice();
 if(sheet.open){sheet.close();sheet.inert=true;}
}
sheet.addEventListener('close',()=>{
 if(!sheet.open){
   sheet.inert=true;
   const secret=sheet.querySelector('input[type=password]');
   if(secret)secret.value='';
 }
});
function goBack(){if(closeChoice())return true;if(sheet.open){closeSheet();return true}if(tab!=='today'){nav('today');return true}return false}
function openTarget(id,chat){refresh();if(chat){replyTarget=id;nav('chat');$('#input').focus()}else if(byId(id))detail(id)}
function source(mid){
 closeSheet();
 const index=S.messages.findIndex(m=>m.id===Number(mid));
 if(index<0){
   const original=api('messageSource',{id:Number(mid)});
   if(!original){notify('未找到原对话');return;}
   chatThrough=original.through;chatLimit=50;refresh();
 }
 else chatLimit=Math.max(chatLimit,S.messages.length-index);
 nav('chat');
 const node=document.getElementById('msg-'+mid);if(node){node.scrollIntoView({block:'center'});node.classList.add('focused')}
}
function send(batch=false){const input=$('#input');let body=input.value.trim();
 chatThrough=null;
 if(!body&&!S.file)throw Error('请输入要整理的内容');if(replyTarget&&byId(replyTarget))body=`关于事项 #${replyTarget}「${byId(replyTarget).title}」：${body}`;
 batchRequested=batch||!!S.file;api('send',{body,batch});input.value='';input.blur();replyTarget=0;refresh();main.scrollTop=main.scrollHeight;
}
function batchPanel(){
 const cards=S.drafts;
 const choices=cards.map(d=>{
   const times=itemTimes(d.item).map(pair=>pair.join(' '));
   return `<label class="card batch-choice"><input type="checkbox" name="choice" value="${d.id}" checked><span><strong>${esc(d.item.title)}</strong><small>${esc([d.item.category,...times].join(' · '))}</small></span></label>`;
 }).join('');
 const more='<details class="batch-options"><summary>更多整理选项</summary>'+btn('全选 / 反选','selectAll')+field('统一分类（可选）',input('category','','text','placeholder="保留每张卡片的分类"'))+btn('从近期对话提取','extract')+'</details>';
 const body=cards.length?'<p class="hint">勾选要入库的条目，入库后自动配置提醒并保留来源溯源：</p>'+choices+more:empty('当前没有待确认的整理卡');
 const footer=cards.length?saveButton('一键存入所选'):btn('从近期对话提取','extract','','primary-btn');
 modal('✨ 批量整理确认清单（'+cards.length+' 项）',body,footer,f=>{const ids=f.getAll('choice').map(Number);if(!ids.length)throw Error('请至少选择一张卡片');mutate('accept',{ids,category:f.get('category').trim()},'已存入归档');closeSheet()});
}
function action(act,id=''){
 switch(act){
 case 'close':closeSheet();break;
 case 'nav':nav(id);break;
 case 'fullCourse':closeSheet();api('openTimetable',{route:id||'schedules',scheduleId:agendaSchedule||''});break;
 case 'scheduleTools':scheduleTools();break;
 case 'agendaToday':weekOffset=0;selectedWeekday=(day().getDay()+6)%7;draw();break;
 case 'activeSchedule':agendaSchedule='';draw();break;
 case 'agendaDay':calendarMode='day';selectedWeekday=Number(id);draw();break;
 case 'newAgenda':{
   const planDate=calendarMode==='tasks'?newRangeTaskDate():ymd(day(weekOffset*7-(day().getDay()+6)%7+selectedWeekday));
   editor({kind:'task',category:'生活',title:'',detail:'',planDate});break;
 }
 case 'taskRange':chooseTaskRange(id);break;
 case 'moreRangeTasks':rangeTaskLimit+=rangeTaskPage;renderRangeTasks();break;
 case 'archiveCourse':api('openTimetable',{item:Number(id)});break;
 case 'chat':closeSheet();nav('chat');$('#input').focus();break;
 case 'detail':{
   const i=byId(id);
   if(i?.nativeCourse)api('openTimetable',{courseId:i.nativeCourse,scheduleId:i.schedule,sessionId:i.session,date:i.date,originalDate:i.originalDate});
   else detail(id);
   break;
 }
 case 'toggle':mutate('toggle',{id:Number(id)});break;
 case 'mode':calendarMode=id;draw();break;
 case 'shift':weekOffset+=Number(id);draw();break;
 case 'cat':cat=id;draw();break;
 case 'tag':tag=id;draw();break;
 case 'type':type=id;draw();break;
 case 'ask':if(!S.text.active)throw Error('请先在设置中接入文本模型');nav('chat');$('#input').value=terms?'帮我在归档中查找：'+terms:'帮我在归档中查找：';$('#input').focus();break;
 case 'earlier':showEarlier();break;
 case 'latestChat':chatThrough=null;chatLimit=50;refresh();main.scrollTop=main.scrollHeight;break;
 case 'moreArchive':appendArchivePage();break;
 case 'example':$('#input').value='明天下午三点提醒我交实验报告';$('#input').focus();break;
 case 'send':send();break;
 case 'stop':batchRequested=false;mutate('stop',{id:Number(id)});break;
 case 'retry':chatThrough=null;mutate('send',{retry:Number(id)});break;
 case 'saveDraft':mutate('accept',{ids:[Number(id)]},'已存入归档');break;
 case 'dismiss':mutate('dismiss',{id:Number(id)},'已忽略');break;
 case 'editDraft':editor(S.drafts.find(d=>d.id===Number(id)).item,Number(id));break;
 case 'batch':batchPanel();break;
 case 'selectAll':{let checks=[...sheet.querySelectorAll('[name=choice]')],on=checks.some(c=>!c.checked);checks.forEach(c=>c.checked=on);break}
 case 'extract':if(!S.text.active)throw Error('从近期对话批量提取需要启用文本模型');closeSheet();batchRequested=true;if($('#input').value.trim())send(true);else{chatThrough=null;mutate('send',{body:'请批量整理近期对话中尚未归档、尚未生成待确认卡的事项。',batch:true})}break;
 case 'attach':modal('添加资料',btn('选择 PDF 或文本文件','chooseFile','','secondary')+field('或粘贴网页链接',input('url','','url','placeholder="https://…"')),saveButton('添加网页'),f=>{mutate('webpage',{url:f.get('url')});closeSheet()});break;
 case 'chooseFile':closeSheet();api('file',{kind:'document'});break;
 case 'unfile':mutate('unfile');break;
 case 'sourceFile':api('sourceFile',{id:Number(id)});break;
 case 'unreply':replyTarget=0;draw();break;
 case 'source':source(id);break;
 default:if(!viewAction(act,id))formAction(act,id);
 }}
document.addEventListener('click',e=>{const b=e.target.closest('[data-a]');if(!b)return;try{action(b.dataset.a,b.dataset.id)}catch(error){notify(error.message)}});
$('#sheetForm').addEventListener('submit',e=>{e.preventDefault();try{submitSheet?.(new FormData(e.target))}catch(error){notify(error.message)}});
document.addEventListener('input',e=>{if(e.target.id==='search'&&!e.isComposing){terms=e.target.value;renderArchiveResults(90)}});
$('#search').addEventListener('compositionend',e=>{terms=e.target.value;renderArchiveResults(90)});
// Keep focus on the composer until the tap finishes. Some Android IMEs resize the
// page between pointer-down and click when the button takes focus.
$('[data-a=send]').addEventListener('mousedown',e=>e.preventDefault());
$('#input').addEventListener('keydown',e=>{
 if(e.key==='Enter'&&!e.shiftKey&&!e.isComposing&&e.keyCode!==229){
    e.preventDefault();if(!S.busy)try{send()}catch(error){notify(error.message)}
 }
});
sheet.addEventListener('click',e=>{if(e.target===sheet){const r=sheet.getBoundingClientRect();if(e.clientX<r.left||e.clientX>r.right||e.clientY<r.top||e.clientY>r.bottom)closeSheet()}});
matchMedia('(prefers-color-scheme: dark)').addEventListener?.('change',()=>draw());
setInterval(()=>{
 if(document.hidden||sheet.open)return;
 if(tab==='today')refresh();
 else if(tab==='course'&&calendarMode==='tasks'&&$('#taskDates').dataset.today!==todayKey())renderRangeTasks();
},60000);
