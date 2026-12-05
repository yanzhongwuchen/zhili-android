'use strict';
const $=s=>document.querySelector(s), main=$('#chatMessages'),sheet=$('#sheet');
const kinds={task:'待办',event:'日程',course:'课程',idea:'灵感',note:'笔记',habit:'习惯',checklist:'清单'};
const tabs={today:'今日',course:'日程',chat:'对话',archive:'归档',settings:'设置'};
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
let chatThrough=null, chatSession=0;
function currentChat(){
 chatSession=0;chatThrough=null;chatLimit=50;
}
function openSession(id){
 currentChat();
 if(Number(id)!==S.currentSession)chatSession=Number(id);
 closeSheet();refresh();nav('chat');
}
function sessionHistory(before){
 const page=api('sessions',before?{before:Number(before)}:{});
 const entries=page.slice(0,40);
 const body=entries.map(row=>{
   const title=row.title.trim()||'未命名会话';
   const date=new Date(row.started).toLocaleDateString('zh-CN');
   const meta=(row.id===S.currentSession?'当前 · ':'')+date+' · '+row.count+' 条消息';
   return '<div class="session-row"><button type="button" class="bare session-open" data-a="openSession" data-id="'+row.id+'"><strong>'+esc(title)+'</strong><small>'+esc(meta)+'</small></button>'+btn('删除','confirmSessionDelete',row.id,'link')+'</div>';
 }).join('')||empty('暂无会话');
 modal('历史会话',body,btn('搜索正文','searchHistory','','secondary')+(before?btn('回到最近','sessionHistory','','secondary'):'')+(page.length>40?btn('更早会话','sessionHistory',entries[39].id,'secondary'):'')+btn('关闭','close','','secondary'));
}
let historyRequest=0;
function historyResult(request,raw){
 const output=$('#historyHits');
 if(sheet.open && output && output.dataset.request===String(request))
   output.dispatchEvent(new CustomEvent('history-results',{detail:JSON.parse(raw)}));
}
function searchHistory(){
 const search=field('搜索会话正文',input('historyTerm','','search','maxlength="160" required enterkeyhint="search"'));
 modal('搜索历史会话',search+'<div id="historyHits" aria-live="polite"></div>',
   btn('返回会话列表','sessionHistory','','secondary')+saveButton('搜索'),f=>run(f.get('historyTerm').trim(),0));
 const output=$('#historyHits'),term=$('#sheetForm').elements.historyTerm;
 let current='';
 function run(q,before){
   if(!q)return;
   current=q;
   const request=++historyRequest;
   output.dataset.request=String(request);
   if(!before)output.innerHTML='';
   output.querySelector('.more-hits')?.remove();
   output.setAttribute('aria-busy','true');
   Device.searchHistory(request,q,before);
 }
 term.addEventListener('input',()=>{output.dataset.request='';output.replaceChildren();output.removeAttribute('aria-busy');});
 output.addEventListener('history-results',e=>{
   output.removeAttribute('aria-busy');
   const result=e.detail;
   if(result.error){notify(result.error);return;}
   const hits=result.rows.slice(0,40);
   if(!hits.length && !output.childElementCount){output.innerHTML=empty('没有匹配的消息');return;}
   for(const hit of hits){
     const meta=new Date(hit.at).toLocaleString('zh-CN')+' · '+(hit.role==='user'?'我':'智理');
     const pos=hit.excerpt.toLowerCase().indexOf(current.toLowerCase());
     const preview=pos<0?esc(hit.excerpt):esc(hit.excerpt.slice(0,pos))+'<mark>'+esc(hit.excerpt.slice(pos,pos+current.length))+'</mark>'+esc(hit.excerpt.slice(pos+current.length));
     output.insertAdjacentHTML('beforeend','<div class="session-row"><button type="button" class="bare session-open" data-a="source" data-id="'+hit.id+'"><strong>'+preview+'</strong><small>'+esc(meta)+'</small></button></div>');
   }
   if(result.rows.length>40){
     const more=document.createElement('button');more.type='button';more.className='secondary more-hits';more.textContent='更早的匹配消息';
     more.onclick=()=>run(current,hits[hits.length-1].id);output.append(more);
   }
 });
 term.focus();
}
function confirmSessionDelete(id){
 const title=sheet.querySelector('.session-open[data-id="'+Number(id)+'"] strong')?.textContent||'所选会话';
 modal('删除会话','<p>删除「'+esc(title)+'」的全部消息和待确认卡？已存入的事项和提醒会保留。删除后无法撤销。</p>',
    btn('取消','sessionHistory','','secondary')+btn('删除会话','deleteSession',id,'danger'));
 sheet.querySelector('[data-a="sessionHistory"]').focus();
}
function refresh(){try{
 const previous=S, next=api('state',{session:chatSession,count:chatLimit,through:chatThrough??undefined,itemRevision:S.itemRevision});
 if(chatSession && chatSession!==next.session){currentChat();}
 next.items??=previous.items;lastOverview=null;lastAgendaWeek=null;S=next;for(const d of S.drafts)d.item=JSON.parse(d.payload);draw();
 if(previous.busy&&!S.busy){
   const showBatch=batchRequested||S.options.reviewMode==='batch';batchRequested=false;
   if(showBatch&&tab==='chat'&&!sheet.open){
     const known=new Set(previous.drafts.map(d=>d.id));
     if(S.drafts.some(d=>d.session_id===S.session && !known.has(d.id)))batchPanel();
   }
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
function openTarget(id,chat){if(chat)currentChat();refresh();if(chat){replyTarget=id;nav('chat');$('#input').focus()}else if(byId(id))detail(id)}
function source(mid){
 closeSheet();
 const index=S.messages.findIndex(m=>m.id===Number(mid));
 if(index<0){
   const original=api('messageSource',{id:Number(mid)});
   if(!original){notify('未找到原对话');return;}
   chatSession=original.session_id===S.currentSession?0:original.session_id;chatThrough=original.through;chatLimit=50;refresh();
 }
 else chatLimit=Math.max(chatLimit,S.messages.length-index);
 nav('chat');
 const node=document.getElementById('msg-'+mid);if(node){node.scrollIntoView({block:'center'});node.classList.add('focused')}
}
function send(batch=false){const input=$('#input');let body=input.value.trim();
 const previousSession=S.currentSession;
 currentChat();
 if(!body&&!S.file)throw Error('请输入要整理的内容');if(replyTarget&&byId(replyTarget))body=`关于事项 #${replyTarget}「${byId(replyTarget).title}」：${body}`;
 batchRequested=batch||!!S.file;api('send',{body,batch});input.value='';resizeComposer();input.blur();replyTarget=0;refresh();main.scrollTop=main.scrollHeight;
 if(S.currentSession!==previousSession)notify("已自动开始新会话，之前的消息可在历史会话查看");
}
function batchPanel(all=false){
 const local=S.drafts.filter(d=>d.session_id===S.session);
 const cards=all?S.drafts:local;
 const scope=all?btn('只看本会话','batch','','secondary'):(cards.length<S.drafts.length?btn('查看全部待确认（'+S.drafts.length+'）','batchAll','','secondary'):'');
 const choices=cards.map(d=>{
   const times=itemTimes(d.item).map(pair=>pair.join(' '));
   return `<label class="card batch-choice"><input type="checkbox" name="choice" value="${d.id}" ${d.session_id===S.session?'checked':''}><span><strong>${esc(d.item.title)}</strong><small>${esc([d.item.category,...times].join(' · '))}</small></span></label>`;
 }).join('');
 const more='<details class="batch-options"><summary>更多整理选项</summary>'+btn('全选 / 反选','selectAll')+field('统一分类（可选）',input('category','','text','placeholder="保留每张卡片的分类"'))+btn('从近期对话提取','extract')+'</details>';
 const body=cards.length?'<p class="hint">勾选要入库的条目，入库后自动配置提醒并保留来源溯源：</p>'+choices+more:empty('本会话没有待确认的整理卡');
 const footer=scope+(cards.length?saveButton('一键存入所选'):btn('从近期对话提取','extract','','primary-btn'));
 modal('✨ 批量整理确认清单（'+cards.length+' 项）',body,footer,f=>{const ids=f.getAll('choice').map(Number);if(!ids.length)throw Error('请至少选择一张卡片');mutate('accept',{ids,category:f.get('category').trim()},'已存入归档');closeSheet()});
}
function action(act,id=''){
 switch(act){
 case 'close':closeSheet();break;
 case 'nav':nav(id);break;
 case 'completed':showCompleted=!showCompleted;renderToday();break;
 case 'todayMore':modal('今日',setting('桌面小组件','','widget')+setting('切换深浅色','','quickTheme'),btn('关闭','close','','secondary'));break;
 case 'archiveNew':modal('新建',setting('手动新建记录','','manual')+setting('新建分类','','editCategory'),btn('取消','close','','secondary'));break;
 case 'archiveMode':aiSearch=id==='ai';renderArchive();$('#search').focus();break;
 case 'clearQuery':terms='';renderArchive();$('#search').focus();break;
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
 case 'searchHistory':searchHistory();break;
 case 'sessionHistory':sessionHistory(id);break;
 case 'openSession':openSession(id);break;
 case 'currentChat':openSession(S.currentSession);break;
 case 'confirmSessionDelete':confirmSessionDelete(id);break;
 case 'deleteSession':{
   api('deleteSession',{session:Number(id)});
   if(chatSession===Number(id)||S.session===Number(id))currentChat();
   refresh();sessionHistory();notify('会话已删除');break;
 }
 case 'chat':currentChat();refresh();closeSheet();nav('chat');$('#input').focus();break;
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
 case 'ask':if(!S.text.active)throw Error('请先在设置中接入文本模型');currentChat();refresh();nav('chat');$('#input').value=terms?'帮我在归档中查找：'+terms:'帮我在归档中查找：';$('#input').focus();break;
 case 'earlier':showEarlier();break;
 case 'latestChat':chatThrough=null;chatLimit=50;refresh();main.scrollTop=main.scrollHeight;break;
 case 'moreArchive':appendArchivePage();break;
 case 'example':if(!$('#input').value)$('#input').value='明天下午三点提醒我交实验报告';resizeComposer();$('#input').focus();break;
 case 'send':send();break;
 case 'stop':batchRequested=false;mutate('stop',{id:Number(id)});break;
 case 'retry':chatThrough=null;mutate('send',{retry:Number(id)});break;
 case 'saveDraft':mutate('accept',{ids:[Number(id)]},'已存入归档');break;
 case 'dismiss':mutate('dismiss',{id:Number(id)},'已忽略');break;
 case 'editDraft':editor(S.drafts.find(d=>d.id===Number(id)).item,Number(id));break;
 case 'batch':batchPanel();break;
 case 'batchAll':batchPanel(true);break;
 case 'selectAll':{let checks=[...sheet.querySelectorAll('[name=choice]')],on=checks.some(c=>!c.checked);checks.forEach(c=>c.checked=on);break}
 case 'extract':currentChat();if(!S.text.active)throw Error('从近期对话批量提取需要启用文本模型');closeSheet();batchRequested=true;if($('#input').value.trim())send(true);else{chatThrough=null;mutate('send',{body:'请批量整理近期对话中尚未归档、尚未生成待确认卡的事项。',batch:true})}break;
 case 'attach':modal('添加网页',field('网页链接',input('url','','url','required placeholder="https://…"')),saveButton('添加网页'),f=>{mutate('webpage',{url:f.get('url')});closeSheet()});break;
 case 'chooseFile':closeSheet();api('file',{kind:'document'});break;
 case 'unfile':mutate('unfile');break;
 case 'replaceFile':api('replaceFile',{id:Number(id)});break;
 case 'sourceFile':api('sourceFile',{id:Number(id)});break;
 case 'unreply':replyTarget=0;draw();break;
 case 'source':source(id);break;
 default:if(!viewAction(act,id))formAction(act,id);
 }}
document.addEventListener('click',e=>{const b=e.target.closest('[data-a]');if(!b)return;try{action(b.dataset.a,b.dataset.id)}catch(error){notify(error.message)}});
$('#sheetForm').addEventListener('submit',e=>{e.preventDefault();try{submitSheet?.(new FormData(e.target))}catch(error){notify(error.message)}});
document.addEventListener('input',e=>{if(e.target.id==='search'&&!e.isComposing){terms=e.target.value;$('#clearQuery').hidden=!terms;renderArchiveResults(90)}});
$('#search').addEventListener('compositionend',e=>{terms=e.target.value;$('#clearQuery').hidden=!terms;renderArchiveResults(90)});
// Keep focus on the composer until the tap finishes. Some Android IMEs resize the
// page between pointer-down and click when the button takes focus.
$('.composer-row').addEventListener('mousedown',e=>{if(e.target.closest('button'))e.preventDefault()});
function resizeComposer(){
 const input=$('#input');
 input.style.height='auto';
 input.style.height=Math.min(input.scrollHeight,112)+'px';
 $('#chatSuggestions').hidden=!!input.value||S.busy||S.session!==S.currentSession;
}
$('#input').addEventListener('input',resizeComposer);
for(const page of document.querySelectorAll('.view:not(.chat-view)')){
 page.addEventListener('scroll',()=>page.classList.toggle('scrolled',page.scrollTop>16),{passive:true});
}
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
 else if(tab==='course'&&calendarMode!=='tasks'&&$('#agendaReturnLabel').dataset.today!==todayKey())renderCalendar();
},60000);
