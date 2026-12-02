'use strict';

const weekdays = ['周一','周二','周三','周四','周五','周六','周日'];
const navIcons = {today:'☀️',course:'📅',chat:'💬',archive:'🗂️',settings:'⚙️'};
const personas = {secretary:'高效秘书',companion:'温暖陪伴',coach:'严厉督促',custom:'自定义'};
const personaPrompts = {secretary:'简洁、具体地提取行动和细节。',companion:'用温柔和有耐心的语气回应。',coach:'直接指出尚待落实的行动，语气坚定。'};
const termStart = () => new Date(S.options.semester+'T00:00');
const clock = d => `${pad(d.getHours())}:${pad(d.getMinutes())}`;
const weekLabel = (d,semester) => {const n=weekOf(d,semester); return n<1?'学期尚未开始':`第 ${n} 周 · ${n%2?'单':'双'}周`};
const courseSlot = i => `第 ${i.period||1}–${i.periodEnd||i.period||1} 节`;
function courseBadge(i, now) {
 if (!i.clock) return courseSlot(i);
 const [hour, minute] = i.clock.split(':').map(Number);
 const start = new Date(now);
 start.setHours(hour, minute, 0, 0);
 const minutes = Math.ceil((start - now) / 60000);
 if (minutes > 0 && minutes <= 60) return minutes+'分钟后';
 if (minutes === 0) return '现在开始';
 return (hour >= 18 ? '今晚 ' : '今日 ') + i.clock;
}
const accentClass = i => 'course-tone-'+(i.tone ?? ((i.id-1)%6));
let lastOverview;
function readOverview(date,days){
 if(!S.nativeTimetable)return null;
 const key=ymd(date);
 if(lastOverview?.state===S && lastOverview.date===key && lastOverview.days===days)return lastOverview.board;
 const board=api('courseOverview',{date:key,days});
 lastOverview=board.ready&&!board.error?{state:S,date:key,days,board}:null;
 return board.ready?board:null;
}
function scheduleOverview(date,days){
 const board=readOverview(date,days);
 nativeLessons.clear();
 for(const lesson of board?.rows||[]){
   lesson.id='native-'+encodeURIComponent(JSON.stringify([lesson.schedule,lesson.session,lesson.date,lesson.originalDate]));
   nativeLessons.set(lesson.id,lesson);
 }
 return board;
}
const entryButton = (i,body,cls) => `<button type="button" class="${cls}" data-a="detail" data-id="${i.id}">${body}</button>`;
const sourcePill = i => i.source ? btn('💬 溯源','source',i.source,'source-pill') : '';
const timeLabel = i => {
 if(i.kind==='course')return i.clock||courseSlot(i);
 if(i.planDate&&!i.startAt)return i.planDate;
 const t=moment(i);
 if(!t)return '';
 const d=new Date(t);
 return ymd(d)===todayKey()?'今日 '+clock(d):ymd(d)===ymd(day(-1))?'昨日 '+clock(d):stamp(t);
};
function streak(i) {
 const logs=new Set(i.logs||[]), d=day();
 const eligible=()=>i.frequency!=='weekdays'||![0,6].includes(d.getDay());
 if(!logs.has(ymd(d)))d.setDate(d.getDate()-1);
 let count=0;
 while(true){
   if(eligible()){if(!logs.has(ymd(d)))break;count++;}
   d.setDate(d.getDate()-1);
 }
 return count;
}
function renderToday() {
 const date=day(), due=S.items.filter(i=>['task','event','checklist'].includes(i.kind)||(!['habit','course'].includes(i.kind)&&i.due));
 const overdue=due.filter(i=>!i.done&&moment(i)>0&&moment(i)<date.getTime());
 const now=due.filter(i=>belongs(i,date));
 const board=S.options.homeCourse?scheduleOverview(date,1):null;
 const courses=board?(board.rows||[]):S.items.filter(i=>courseOn(i,date)).sort((a,b)=>a.period-b.period);
 const habits=S.items.filter(i=>i.kind==='habit'&&!i.done&&(i.frequency!=='weekdays'||![0,6].includes(date.getDay())));
 $('#view-today .page-subtitle span').textContent=`${date.getMonth()+1}月${date.getDate()}日 ${weekdays[(date.getDay()+6)%7]}`;
 $('#todayWeekMeta').hidden=!S.options.homeCourse;
 $('#todayWeekMeta').textContent=board&&!board.id?'':'· '+weekLabel(date,board?.semester);
 updateMarkup($('#overdueContainer'),overdue.length?`<div class="overdue-card"><div class="overdue-head"><span>⚠️ 逾期未完成（已自动滚入今日）</span><span>${overdue.length} 项</span></div>${overdue.map(i=>`<div class="overdue-item">${entryButton(i,`<div class="overdue-item-title">${esc(i.title)}</div><div class="overdue-item-meta">原定 ${esc(timeLabel(i))} · ${esc(i.category)}</div>`,'bare')}<div class="overdue-actions">${btn('顺延','defer',i.id,'mini-pill-btn defer')}${btn('完成','toggle',i.id,'mini-pill-btn done')}</div></div>`).join('')}</div>`:'');
 $('#todayCourseSection').hidden=!S.options.homeCourse;
 $('#todayCourseCount').textContent=courses.length;
 const nowTime=new Date();
 updateMarkup($('#todayCoursesStrip'),courses.map(i=>entryButton(i,`<div class="course-badge">⏰ ${esc(courseBadge(i,nowTime))}</div><div class="course-name">${esc(i.title)}</div><div class="course-meta">${i.location?'<span>📍 '+esc(i.location)+'</span><span>·</span>':''}<span>${esc(i.clock||courseSlot(i))}</span></div>`,'course-mini-card '+accentClass(i))).join('')||empty('今天没有课'));
 $('#todayTodoCount').textContent=now.filter(i=>!i.done).length+' 待办';
 updateMarkup($('#todayTodoList'),now.map(i=>`<div class="todo-row"><button class="checkbox ${i.done?'checked':''}" data-a="toggle" data-id="${i.id}" aria-label="${esc((i.done?'撤销完成：':'完成：')+i.title)}">✓</button><div class="todo-content">${entryButton(i,esc(i.title),'bare todo-title '+(i.done?'done':''))}<div class="todo-meta"><span>🕒 ${esc(timeLabel(i))}</span><span class="tag-pill">${esc(i.category)}</span>${sourcePill(i)}</div></div></div>`).join('')||empty('今天暂无待办与日程'));
 $('#todayHabitSection').hidden=S.options.habits===false;
 $('#habitProgress').textContent=`${habits.filter(habitDone).length}/${habits.length}`;
 updateMarkup($('#todayHabitGrid'),habits.map(i=>`<button class="habit-card ${habitDone(i)?'checked':''}" data-a="toggle" data-id="${i.id}" aria-label="${esc((habitDone(i)?'撤销完成：':'完成：')+i.title)}"><div><div class="habit-name">${esc(i.title)}</div><div class="habit-streak">🔥 连续 ${streak(i)} 天</div></div><span class="habit-ring">${habitDone(i)?'✓':''}</span></button>`).join('')||`<div class="card empty-habit">${empty('还没有习惯记录')}</div>`);
}

let selectedWeekday=(day().getDay()+6)%7;
function renderCalendar(){
 const monday=weekOffset*7-(day().getDay()+6)%7, dates=weekdays.map((_,d)=>day(monday+d));
 const board=scheduleOverview(dates[0],7);
 const courses=dates.map(d=>(board?(board.rows||[]).filter(i=>i.date===ymd(d)):S.items.filter(i=>courseOn(i,d))).sort((a,b)=>a.period-b.period));
 const days=Math.max(5,...courses.map((list,n)=>list.length?n+1:0));
 const inWeek=calendarMode==='week',semester=termStart();
 $('#view-course .page-subtitle').textContent=board?.error?'课程同步未完成 · '+board.error:board?.name||`${semester.getFullYear()}${semester.getMonth()<6?'春':'秋'}季学期 · 支持单双周`;
 $('#calTimetablePane').hidden=!inWeek; $('#calTimelinePane').hidden=inWeek;
 $('#seg-timetable').classList.toggle('active',inWeek);$('#seg-timeline').classList.toggle('active',!inWeek);
 $('#weekLabel').textContent=weekLabel(dates[0],board?.semester);
 const periodTimes=board?.sections||['08:00','08:55','10:00','10:55','14:00','14:55','19:00','19:55'];
 if(inWeek){
   const periods=Math.max(board?.sections?.length||8,...courses.flat().map(i=>Math.min(180,Number(i.periodEnd||i.period||1))));
   renderWeekGrid(courses, dates, days, periods, periodTimes);
   return;
 }
 const first=dates[0].getTime(), end=day(monday+7).getTime();
 const scheduled=dates.map(()=>[]);
 for(const item of S.items){
   if(item.kind==='course')continue;
   const time=moment(item);
   if(time>=first && time<end)scheduled[(new Date(time).getDay()+6)%7].push(item);
 }
 const timelineDays=Math.max(days,selectedWeekday+1,...scheduled.map((list,n)=>list.length?n+1:0));
 $('#dayStrip').innerHTML=dates.slice(0,timelineDays).map((d,n)=>`<button class="day-pill ${n===selectedWeekday?'active':''}" data-a="day" data-id="${n}"><div class="dow">${weekdays[n]}</div><div class="dom">${d.getDate()}</div></button>`).join('');
 const list=[...courses[selectedWeekday],...scheduled[selectedWeekday].filter(i=>!i.done)];
 const when=i=>i.kind==='course'?i.clock||periodTimes[(i.period||1)-1]||'':i.planDate&&!i.startAt?'全天':clock(new Date(moment(i)));
 $('#timelineList').innerHTML=list.sort((a,b)=>when(a).localeCompare(when(b))).map(i=>{
   const course=i.kind==='course',task=i.kind==='task';
   const sub=course?[i.separateTime?i.clock+'–'+i.endClock:courseSlot(i),i.location,i.teacher]:[i.category,i.location,i.due?'提醒 '+stamp(i.due):''];
   return `<div class="timeline-item"><span class="tl-time">${esc(when(i))}</span>${entryButton(i,`<div class="tl-title">${course?'📚':task?'✅':'📅'} ${esc(i.title)}</div><div class="tl-sub">${sub.filter(Boolean).map(esc).join(' · ')}</div>`,'tl-card '+(course?accentClass(i):task?'course-tone-0':'timeline-event'))}</div>`;
 }).join('')||box(empty('当天暂无安排，轻松一下 ✨'));
}
function renderWeekGrid(courses,dates,days,periods,periodTimes){
 const grid=$('#timetableGrid');
 grid.style.gridTemplateColumns=`28px repeat(${days},minmax(0,1fr))`;
 let html='<div></div>'+dates.slice(0,days).map((d,n)=>`<div class="tt-head ${ymd(d)===todayKey()?'today':''}">${weekdays[n]}</div>`).join('');
 const custom=courses.flat().filter(i=>i.separateTime);
 $('#clockCourses').innerHTML=custom.length?'<div class="section-head"><div class="section-title">自定义时段</div></div>'+custom.map(i=>entryButton(i,`<b>${esc(i.title)}</b><div class="tl-sub">${esc(i.date)} · ${esc(i.clock)}–${esc(i.endClock)} · ${esc(i.location)}</div>`,'card bare')).join(''):'';
 const segments=courses.map(list=>{
   const merged=[];
   for(const i of list.filter(i=>!i.separateTime)){
     const start=Math.max(1,Math.min(180,Number(i.period)||1)),end=Math.max(start,Math.min(180,Number(i.periodEnd)||start)),prior=merged.at(-1);
     if(prior&&prior.end>=start){prior.end=Math.max(prior.end,end);prior.items.push(i);}
     else merged.push({start,end,items:[i]});
   }
   return merged;
 });
 for(let n=1;n<=periods;n++){
   html+=`<div class="tt-period"><b>${n}</b><span>${periodTimes[n-1]||''}</span></div>`;
   for(let d=0;d<days;d++){
     const slot=segments[d].find(g=>g.start<=n&&g.end>=n);
     if(!slot){html+='<div class="tt-cell"></div>';continue;}
     if(slot.start!==n)continue;
     const i=slot.items[0],many=slot.items.length>1;
     html+=`<button type="button" class="tt-course ${accentClass(i)}" data-span="${slot.end-n+1}" data-a="${many?'collision':'detail'}" data-id="${slot.items.map(x=>x.id).join(',')}"><span class="tt-course-name">${esc(i.title)}${many?' +'+(slot.items.length-1):''}</span><span class="tt-course-loc">${esc(i.location||'')}</span></button>`;
   }
 }
 grid.innerHTML=html;
 for(const block of grid.querySelectorAll('[data-span]'))block.style.gridRow='span '+block.dataset.span;
}

function extraction(i,id,saved){
 const kind=i.kind==='task'?'TODO':i.kind.toUpperCase();
 const heading=saved?'✓ 已入库 · ':'✨ AI 提取卡片 · ';
 const title=saved?entryButton(i,esc(i.title),'bare extract-title'):`<button type="button" class="bare extract-title" data-a="editDraft" data-id="${id}" title="微调整理卡" aria-label="微调：${esc(i.title)}">${esc(i.title)}</button>`;
 return `<div class="extract-card ${saved?'saved':''}"><div class="extract-head"><span>${heading}${esc(i.category)}</span><span>${esc(kind)}</span></div>${title}<div class="extract-meta">🕒 ${esc(i.due?stamp(i.due):i.startAt||i.planDate||'随时查看')}</div>${saved?'':`<div class="extract-actions">${btn(i.id?'确认更新':'✓ 存入','saveDraft',id,'extract-btn confirm')}${btn('忽略','dismiss',id,'extract-btn secondary')}</div>`}</div>`;
}
const messageRows=new Map();
function updateMessageRows(rows){
 const wanted=new Set(rows.map(([id])=>id));
 for(const [id,row] of messageRows){
   if(!wanted.has(id)){row.node.remove();messageRows.delete(id);}
 }
 let cursor=main.firstElementChild;
 for(const [id,html] of rows){
   let row=messageRows.get(id);
   if(!row || row.html!==html){
     if(row){
       row.node.insertAdjacentHTML('beforebegin',html);
       const node=row.node.previousElementSibling;
       if(cursor===row.node)cursor=node;
       row.node.remove();
       row={html,node};
     }else{
       if(cursor)cursor.insertAdjacentHTML('beforebegin',html);
       else main.insertAdjacentHTML('beforeend',html);
       row={html,node:cursor?cursor.previousElementSibling:main.lastElementChild};
     }
     messageRows.set(id,row);
   }
   if(row.node!==cursor && row.node.nextElementSibling!==cursor)main.insertBefore(row.node,cursor);
   cursor=row.node.nextElementSibling;
 }
}
function showEarlier(){
 const anchor=main.querySelector('.msg-row');
 const top=anchor?.getBoundingClientRect().top;
 chatLimit+=50;
 renderChat();
 if(anchor?.isConnected)main.scrollTop+=anchor.getBoundingClientRect().top-top;
}
function renderChat(pinToLatest=false){
 const top=pinToLatest?0:main.scrollTop;
 const stick=pinToLatest||main.scrollHeight-top-main.clientHeight<70;
 $('#personaSelect').value=Object.keys(personas).find(k=>personas[k]===(S.options.persona||'高效秘书'))||'custom';
 $('#activeModelLabel').textContent=S.text.active?'文本路由: '+S.text.model+' (BYOK)':'本机速记 · 接入模型';
 updateMarkup($('#attachment'),(S.file?btn('附件：'+S.file+' ×','unfile','','tool-chip'):'')+(replyTarget&&byId(replyTarget)?btn('回复：'+byId(replyTarget).title+' ×','unreply','','tool-chip'):''));
 $('#attachment').hidden=!$('#attachment').childElementCount;
 $('[data-a=send]').disabled=S.busy;
 const visible=S.messages.slice(-chatLimit);
 const related=new Map(visible.map(m=>[m.id,{drafts:[],links:[],file:null}]));
 for(const file of S.attachments){
   const data=related.get(file.message);
   if(data&&!data.file)data.file=file;
 }
 for(const draft of S.drafts)related.get(draft.reply)?.drafts.push(draft);
 if(S.links.length){
   const items=new Map(S.items.map(i=>[i.id,i]));
   for(const link of S.links){
     const record=items.get(link.item_id);
     if(record)related.get(link.message_id)?.links.push(record);
   }
 }
 const rows=[];
 if(S.messages.length>chatLimit)rows.push(['earlier',btn('查看更早的对话','earlier','','tool-chip')]);
 for(const m of visible){
   const data=related.get(m.id), file=data.file, user=m.role==='user';
   const status=m.state==='pending'?'<small>正在整理…</small>':m.state!=='ok'?`<small>${esc(m.state)} ${btn('重试','retry',m.id,'tool-chip')}</small>`:'';
   const html=`<article class="msg-row ${user?'user':'ai'}" id="msg-${m.id}"><div class="msg-bubble">${esc(m.body)}</div>${status}${file?btn(file.name,'sourceFile',m.id,'tool-chip'):''}${data.drafts.map(d=>extraction(d.item,d.id,false)).join('')}${data.links.map(i=>extraction(i,0,true)).join('')}</article>`;
   rows.push([m.id,html]);
 }
 if(!rows.length)rows.push(['empty',`<div class="msg-row ai"><div class="msg-bubble">想整理什么？可以直接告诉我，也可以粘贴一段聊天记录。</div>${btn('明天下午三点提醒我交实验报告','example','','tool-chip')}</div>`]);
 updateMessageRows(rows);
 main.scrollTop=stick?main.scrollHeight:top;
}

let aiSearch=false, searchTurn=0;
const archivePageSize=40;
const moreArchive=$('#archiveMore');
let archiveMatches=[], archiveShown=0, archiveFilterKey='', archiveItems=null;
const lastMarkup=new WeakMap();
function updateMarkup(node,html){
 if(lastMarkup.get(node)===html)return;
 node.innerHTML=html;
 lastMarkup.set(node,html);
}
const archiveSearchText=new WeakMap();
function searchableText(item){
 if(!archiveSearchText.has(item)){
   archiveSearchText.set(item,[item.title,item.detail,item.category,...(item.tags||[])].join(' ').toLowerCase());
 }
 return archiveSearchText.get(item);
}
function archiveCard(i){
   const checks=(i.checks||[]).map((c,n)=>`<button class="checklist-preview-item bare ${c.done?'completed':''}" data-a="subcheck" data-id="${i.id},${n}" aria-pressed="${!!c.done}"><span>${c.done?'☑️':'⬜'}</span><span>${esc(c.text)}</span></button>`).join('');
   return `<article class="archive-card" data-a="detail" data-id="${i.id}"><div class="archive-card-head"><span class="type-badge type-${esc(i.kind)}">${esc(kinds[i.kind])} · ${esc(i.category)}</span>${sourcePill(i)}</div>${entryButton(i,esc(i.title),'bare archive-title')}${checks||`<div class="archive-preview">${esc((i.detail||'').slice(0,88))}${(i.detail||'').length>88?'…':''}</div>`}<div class="todo-meta archive-meta">${(i.tags||[]).map(t=>btn('#'+t,'tag',t,'tag-pill')).join('')}<span class="archive-date">${esc(timeLabel(i))}</span></div></article>`;
}
function appendArchivePage(){
 const next=archiveMatches.slice(archiveShown,archiveShown+archivePageSize);
 if(next.length)$('#results').insertAdjacentHTML('beforeend',next.map(archiveCard).join(''));
 archiveShown+=next.length;
 moreArchive.hidden=archiveShown>=archiveMatches.length;
}
function renderArchiveResults(){
 const q=terms.trim().toLowerCase();
 const key=JSON.stringify([cat,type,tag,q,aiSearch,todayKey()]);
 if(archiveItems===S.items && key===archiveFilterKey)return;
 archiveItems=S.items;
 const sameFilter=key===archiveFilterKey, previous=archiveMatches, previousCount=archiveShown;
 const limit=sameFilter?Math.max(archivePageSize,archiveShown):archivePageSize;
 archiveFilterKey=key;
 archiveMatches=S.items.filter(i=>(!cat||i.category===cat)&&(!type||i.kind===type)&&(!tag||(i.tags||[]).includes(tag))&&(!q||aiSearch||searchableText(i).includes(q)));
 archiveShown=Math.min(limit,archiveMatches.length);
 const visible=archiveMatches.slice(0,archiveShown), results=$('#results');
 if(sameFilter && archiveShown>0 && previousCount===archiveShown && visible.every((item,n)=>item.id===previous[n].id)){
   for(let n=0;n<visible.length;n++){
     const item=visible[n], old=previous[n];
     // Ledger increments the record version on edits and category changes.
     if(item!==old && (item.version==null || item.version!==old.version)){
       results.children[n].outerHTML=archiveCard(item);
     }
   }
 }else{
   results.innerHTML=visible.length?visible.map(archiveCard).join(''):box(empty(S.items.length?'没有符合条件的记录':'暂时没有归档记录'));
 }
 moreArchive.hidden=archiveShown>=archiveMatches.length;
}
let observingArchive=false;
const archiveObserver='IntersectionObserver' in window?new IntersectionObserver(entries=>{
   if(tab==='archive'&&!moreArchive.hidden&&entries.some(entry=>entry.isIntersecting))appendArchivePage();
 },{root:$('#view-archive'),rootMargin:'320px 0px'}):null;
function renderArchive(){
 const input=$('#search');if(input.value!==terms)input.value=terms;
 input.placeholder=aiSearch?'输入问题，按回车问 AI…':'搜索标题、正文或标签...';
 $('#aiSearchToggle').classList.toggle('active',aiSearch);
 const extra=type||tag?' · '+[kinds[type],tag&&'#'+tag].filter(Boolean).join(' '):'';
 updateMarkup($('#categoryChips'),[['','全部'],...categories().map(c=>[c,c])].map(([v,label])=>btn(label,'cat',v,'cat-chip'+(cat===v?' active':''))).join('')+btn('筛选'+extra,'filters','','cat-chip'));
 const answer=$('#aiSearchAnswer');
 const pos=S.messages.findIndex(m=>m.id===searchTurn);
 const result=pos>=0&&S.messages[pos+1]?.role==='assistant'?S.messages[pos+1]:null;
 answer.hidden=!aiSearch||pos<0;
 if(!answer.hidden)answer.textContent=result?.body||(S.messages[pos].state==='pending'?'正在检索归档…':S.messages[pos].state);
 renderArchiveResults();
}
function draw(pinChat=false){
 if(tab==='course'&&!S.options.homeCourse&&!S.options.navCourse)tab='today';
 const dark=S.options.theme==='dark'||(S.options.theme!=='light'&&S.systemDark);
 document.documentElement.dataset.theme=dark?'dark':'light';
 document.documentElement.dataset.motion=S.reduceMotion?'reduce':'normal';
 if(lastTheme!==dark){api('theme',{dark});lastTheme=dark;}
 for(const el of document.querySelectorAll('.view'))el.classList.toggle('active',el.id==='view-'+tab);
 if(tab==='settings')updateMarkup($('#settingsContainer'),settings());
 else if(tab==='chat')renderChat(pinChat);
 else ({today:renderToday,archive:renderArchive,course:renderCalendar})[tab]();
 if(archiveObserver && observingArchive!==(tab==='archive')){
   observingArchive=tab==='archive';
   if(observingArchive)archiveObserver.observe(moreArchive);
   else archiveObserver.disconnect();
 }
 const nav=$('#bottomNav');
 const navMode=S.options.navCourse?'with-course':'standard';
 if(nav.dataset.mode!==navMode){
   nav.innerHTML=Object.entries(tabs).filter(([k])=>k!=='course'||S.options.navCourse).map(([k,label])=>`<button class="nav-item" data-a="nav" data-id="${k}" aria-label="${esc(label)}"><span class="nav-icon">${navIcons[k]}</span><span>${esc(label)}</span></button>`).join('');
   nav.dataset.mode=navMode;
 }
 for(const button of nav.children){
   const selected=button.dataset.id===tab;
   button.classList.toggle('active',selected);
   const current=selected?'page':'false';
   if(button.getAttribute('aria-current')!==current)button.setAttribute('aria-current',current);
 }
}
