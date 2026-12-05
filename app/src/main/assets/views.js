'use strict';

const weekdays = ['周一','周二','周三','周四','周五','周六','周日'];
const navIcons={today:'sun',course:'cal',chat:'chat',archive:'archive',settings:'gear'};
function icon(name){return '<svg class="ic" aria-hidden="true"><use href="#i-'+name+'"></use></svg>';}
let showCompleted=false;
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
let agendaSchedule='';
function readOverview(date,days,scheduleId=''){
 if(!S.nativeTimetable)return null;
 const key=ymd(date);
 if(lastOverview?.state===S && lastOverview.date===key && lastOverview.days===days && lastOverview.scheduleId===scheduleId)return lastOverview.board;
 const board=api('courseOverview',{date:key,days,scheduleId});
 lastOverview=board.ready&&!board.error?{state:S,date:key,days,scheduleId,board}:null;
 return board.ready?board:null;
}
function scheduleOverview(date,days,scheduleId=''){
 const board=readOverview(date,days,scheduleId);
 nativeLessons.clear();
 for(const lesson of board?.rows||[]){
   lesson.id='native-'+encodeURIComponent(JSON.stringify([lesson.schedule,lesson.session,lesson.date,lesson.originalDate]));
   nativeLessons.set(lesson.id,lesson);
 }
 return board;
}
const entryButton = (i,body,cls) => `<button type="button" class="${cls}" data-a="detail" data-id="${i.id}">${body}</button>`;
const sourcePill = i => i.source ? btn('溯源','source',i.source,'source-pill') : '';
const timeLabel = i => {
 if(i.kind==='course')return i.clock||courseSlot(i);
 if(i.planDate&&!plannedTime(i))return i.planDate;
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
function eventTimeOn(item,date){
 if(item.kind!=='event'||!item.startAt||!item.endAt)return null;
 const start=Date.parse(item.startAt),end=Date.parse(item.endAt);
 if(!(end>start))return null;
 const from=date.getTime(),until=nextMidnight(date);
 const startClock=clock(new Date(start)),endClock=clock(new Date(end));
 if(start<from && end>=until)return {time:'全天',label:'跨日日程',order:''};
 if(start<from)return {time:endClock,label:'结束',order:''};
 if(end>until)return {time:startClock,label:'开始',order:startClock};
 const finish=end===until?'次日 00:00':endClock;
 return {time:startClock,label:'至 '+finish,order:startClock};
}
function renderToday(){
 const date=day(), tomorrow=nextMidnight(date), today=[], overdue=[];
 for(const item of S.items){
   if(['habit','course'].includes(item.kind))continue;
   const span=agendaSpan(item);
   if(overlaps(span,date.getTime(),tomorrow))today.push(item);
   else if(span&&!item.done&&span.last<date.getTime())overdue.push(item);
 }
 const byTime=(a,b)=>moment(a)-moment(b);
 const open=today.filter(i=>!i.done).sort(byTime), done=today.filter(i=>i.done).sort(byTime);
 overdue.sort(byTime);
 const total=today.length+overdue.length;
 const board=S.options.homeCourse?scheduleOverview(date,1):null;
 const courses=!S.options.homeCourse?[]:board?(board.rows||[]):S.items.filter(i=>courseOn(i,date));
 const currentClock=clock(new Date());
 const upcoming=courses.filter(i=>i.clock&&(i.endClock?i.endClock>currentClock:i.clock>=currentClock)).sort((a,b)=>a.clock.localeCompare(b.clock));
 const next=upcoming[0], focus=next||open[0]||overdue[0];
 const active=next&&next.clock<=currentClock;
 const focusLabel=next?(active?'正在上课':'下一节 · '+courseBadge(next,new Date())):open.length?'今日待办':overdue.length?'逾期待办':'今日安排';
 const focusTime=next?[next.clock,next.endClock].filter(Boolean).join(' – '):focus?timeLabel(focus):'';
 const focusPlace=next?next.location:focus?.category;
 $('#todayDate').textContent=`${date.getMonth()+1}月${date.getDate()}日`;
 $('#view-today .page-subtitle span').textContent=weekdays[(date.getDay()+6)%7];
 $('#todayWeekMeta').hidden=!S.options.homeCourse||!!(board&&!board.id);
 $('#todayWeekMeta').textContent=' · '+weekLabel(date,board?.semester);
 updateMarkup($('#todayFocus'),`<div class="focus-k"><i></i>${esc(focusLabel)}</div><div class="focus-t">${esc(focus?.title||(done.length?'今日待办已完成':'今天暂无安排'))}</div><div class="focus-m">${focusTime?`<span>${icon('clock')}${esc(focusTime)}</span>`:''}${focusPlace?`<span>${icon(next?'pin':'tag')}${esc(focusPlace)}</span>`:''}</div><progress class="focus-progress" aria-label="今日完成进度" max="${total||1}" value="${done.length}"></progress><div class="focus-f"><span>${S.options.homeCourse?'剩余 '+upcoming.length+' 节课 · ':''}${open.length+overdue.length} 件待办</span><span>已完成 ${done.length}/${total}</span></div>`);
 updateMarkup($('#todayPending'),S.drafts.length?`<button class="pend-bar" data-a="batchAll"><span class="num">${S.drafts.length}</span><b>条整理卡待确认<small>来自 ${new Set(S.drafts.map(d=>d.session_id)).size} 段对话 · 确认后安排提醒</small></b><span class="go">去确认 ${icon('chr')}</span></button>`:'');
 function row(i,late=false){
   const part=eventTimeOn(i,date), t=new Date(moment(i));
   const time=i.planDate&&!plannedTime(i)?'全天':part?.time||clock(t);
   const small=late?`${t.getMonth()+1}/${t.getDate()}`:part?.label||'';
   return `<div class="today-row ${late?'od':''} ${i.done?'done':''}"><button class="chk-hit" data-a="toggle" data-id="${i.id}" aria-label="${esc((i.done?'撤销完成：':'完成：')+i.title)}" aria-pressed="${!!i.done}"><span class="chk-box">${icon('check')}</span></button><div class="time-col">${esc(time)}<small>${esc(small)}</small></div><div class="todo-body">${entryButton(i,esc(i.title),'bare todo-title')}<div class="todo-meta">${esc(i.category)} ${sourcePill(i)}</div></div>${late?btn('顺延','defer',i.id,'defer-btn'):''}</div>`;
 }
 $('#todayTodoCount').textContent=done.length+'/'+total;
 updateMarkup($('#overdueContainer'),overdue.length?`<div class="overdue-head">${icon('alert')}逾期 ${overdue.length}</div>`+overdue.map(i=>row(i,true)).join(''):'');
 updateMarkup($('#todayTodoList'),open.map(i=>row(i)).join('')+(!overdue.length&&!open.length?empty(done.length?'今日待办已全部完成':'今天暂无待办与日程'):'')+(showCompleted?done.map(i=>row(i)).join(''):'')+(done.length?`<button class="fold-btn" data-a="completed" aria-expanded="${showCompleted}">${showCompleted?'收起已完成':'已完成 '+done.length+' 项'} ${icon('chd')}</button>`:''));
 $('#todayCourseSection').hidden=!S.options.homeCourse;
 $('#todayCourseCount').textContent=courses.length;
 updateMarkup($('#todayCoursesStrip'),courses.map(i=>entryButton(i,`${i===next?`<span class="next-tag">${active?'进行中':'下一节'}</span>`:''}<div class="bar"></div><b>${esc(i.title)}</b><span>${esc([i.clock,i.endClock].filter(Boolean).join('–')||courseSlot(i))}</span><span>${esc(i.location)}</span>`,'cc-card '+accentClass(i)+(i===next?' next':''))).join('')||empty('今天没有课'));
 const habits=S.items.filter(i=>i.kind==='habit'&&!i.done&&(i.frequency!=='weekdays'||![0,6].includes(date.getDay())));
 $('#todayHabitSection').hidden=S.options.habits===false;
 $('#habitProgress').textContent=`${habits.filter(habitDone).length}/${habits.length}`;
 updateMarkup($('#todayHabitGrid'),habits.map(i=>`<button class="habit-btn ${habitDone(i)?'on':''}" data-a="toggle" data-id="${i.id}" aria-pressed="${habitDone(i)}"><span class="habit-ring">${icon('check')}</span><b>${esc(i.title)}</b><small>${streak(i)+' 天'}</small></button>`).join('')||`<div class="card empty-habit">${empty('还没有习惯记录')}</div>`);
}
let selectedWeekday=(day().getDay()+6)%7;
function openAgenda(date,scheduleId){
 const parsed=new Date(date+'T00:00');
 const target=date && ymd(parsed)===date?parsed:day();
 const utc=d=>Date.UTC(d.getFullYear(),d.getMonth(),d.getDate());
 const weekday=d=>(d.getDay()+6)%7;
 selectedWeekday=weekday(target);
 weekOffset=Math.round(((utc(target)-utc(day()))/86400000-selectedWeekday+weekday(day()))/7);
 agendaSchedule=scheduleId||'';calendarMode='day';nav('course');
}
function agendaRow(item,periodTimes,date){
 const course=item.kind==='course';
 const at=course?(item.clock||periodTimes[(item.period||1)-1]||''):plannedTime(item);
 const onlyDate=!course && !at && !!item.planDate;
 const part=eventTimeOn(item,date);
 const time=course?at:(onlyDate?'全天':part?.time||clock(new Date(moment(item))));
 const task=item.kind==='task'||item.kind==='checklist';
 const label=course?'课程':task&&(at||onlyDate)?'截止':!at&&!onlyDate?'提醒':kinds[item.kind];
 const meta=[label,part?.label,course?item.location:item.category,item.done?'已完成':''];
 if(!course && item.due && (at||onlyDate))meta.push('提醒 '+stamp(item.due));
 if(course && item.endClock)meta.push(time+'–'+item.endClock);
 const body='<div class="tl-title">'+esc(item.title)+'</div><div class="tl-sub">'+meta.filter(Boolean).map(esc).join(' · ')+'</div>';
 return {course,order:onlyDate?'':part?.order??(time||'99:99'),html:'<div class="timeline-item"><span class="tl-time">'+esc(time||'待定')+'</span>'+entryButton(item,body,'tl-card '+(course?accentClass(item):label==='截止'?'agenda-deadline':'timeline-event')+(item.done?' agenda-done':''))+'</div>'};
}
let lastAgendaWeek;
function agendaBuckets(dates,board){
 const first=dates[0].getTime();
 if(lastAgendaWeek?.state===S && lastAgendaWeek.board===board && lastAgendaWeek.first===first && lastAgendaWeek.schedule===agendaSchedule)return lastAgendaWeek.rows;
 const periodTimes=board?.sections||[];
 const buckets=dates.map(()=>[]);
 const limit=nextMidnight(dates[6]);
 const indices=new Map(dates.map((d,n)=>[ymd(d),n]));
 const courses=board?(board.rows||[]):agendaSchedule?[]:dates.flatMap(d=>S.items.filter(i=>courseOn(i,d)).map(i=>({...i,date:ymd(d)})));
 for(const lesson of courses){const n=indices.get(lesson.date);if(n!==undefined)buckets[n].push(agendaRow(lesson,periodTimes,dates[n]));}
 for(const item of S.items){
   if(item.kind==='course')continue;
   const span=agendaSpan(item);
   if(!overlaps(span,first,limit))continue;
   const start=indices.get(ymd(new Date(Math.max(span.first,first))));
   const end=indices.get(ymd(new Date(Math.min(span.last,limit-1))));
   for(let n=start;n<=end;n++)buckets[n].push(agendaRow(item,periodTimes,dates[n]));
 }
 for(const bucket of buckets)bucket.sort((a,b)=>a.order.localeCompare(b.order));
 lastAgendaWeek={state:S,board,first,schedule:agendaSchedule,rows:buckets};
 return buckets;
}
function weekTimetable(dates,board,lessons){
 if(!lessons.length)return '';
 const days=dates.map(d=>lessons.filter(i=>i.date===ymd(d)).sort((a,b)=>a.period-b.period));
 const columns=days[6].length?7:days[5].length?6:5;
 const count=lessons.reduce((n,i)=>Math.max(n,Number(i.periodEnd||i.period)||1),board?.sections?.length||0);
 // Unusual imported period numbers still have an accessible course list.
 if(count>64||lessons.some(i=>!(i.period>=1)))return box(lessons.map(i=>entryButton(i,esc(i.title)+' · '+esc(courseSlot(i)),'bare agenda-date')).join(''));
 const cells=days.map(list=>{
   const groups=[];
   for(const i of list){
     const last=groups[groups.length-1], end=Math.max(+i.period,+i.periodEnd||0);
     if(last&&i.period<=last.end){last.lessons.push(i);last.end=Math.max(last.end,end);}
     else groups.push({start:+i.period,end,lessons:[i]});
   }
   return groups;
 });
 const isToday=d=>ymd(d)===todayKey();
 let rows='';
 for(let p=1;p<=count;p++){
   let row=`<th scope="row">${p}</th>`;
   for(let d=0;d<columns;d++){
     const g=cells[d].find(g=>g.start<=p&&p<=g.end);
     if(!g)row+=`<td class="${isToday(dates[d])?'current-day':''}"></td>`;
     else if(g.start===p)row+=`<td rowspan="${g.end-g.start+1}">${g.lessons.map(i=>entryButton(i,`<b>${esc(i.title)}</b><span>${esc(i.location||i.clock||'')}</span>`,'week-course '+accentClass(i))).join('')}</td>`;
   }
   rows+='<tr>'+row+'</tr>';
 }
 const heads=dates.slice(0,columns).map((date,d)=>`<th scope="col" class="${isToday(date)?'current-day':''}">${btn(weekdays[d],'agendaDay',d,'bare')}<small>${date.getDate()}日</small></th>`).join('');
 return `<div class="week-scroll"><table class="week-grid"><caption class="sr-only">本周课表，按星期和节次排列</caption><thead><tr><th scope="col">节</th>${heads}</tr></thead><tbody>${rows}</tbody></table></div>`;
}
function renderCalendar(){
 const inWeek=calendarMode==='week',inTasks=calendarMode==='tasks';
 for(const button of document.querySelectorAll('#view-course [data-a=mode]')){
   const active=button.dataset.id===calendarMode;
   button.classList.toggle('active',active);
   button.setAttribute('aria-pressed',String(active));
 }
 $('#calTimetablePane').hidden=!inWeek;
 $('#calTimelinePane').hidden=calendarMode!=='day';
 $('#agendaTasksPane').hidden=!inTasks;
 $('#view-course .week-nav').hidden=inTasks;
 $('#view-course .page-subtitle').hidden=inTasks;
 if(inTasks){
   $('#missingSchedule').hidden=true;
   renderRangeTasks();
   return;
 }
 const monday=weekOffset*7-(day().getDay()+6)%7,dates=weekdays.map((_,d)=>day(monday+d));
 const board=scheduleOverview(dates[0],7,agendaSchedule);
 const buckets=agendaBuckets(dates,board);
 $('#missingSchedule').hidden=!board?.missingSchedule;
 $('#view-course .page-subtitle').textContent=board?.error||[board?.name,board?.semester?weekLabel(dates[0],board.semester):''].filter(Boolean).join(' · ');
 const monthDay=d=>(d.getMonth()+1)+'月'+d.getDate()+'日';
 $('#weekLabel').textContent=inWeek
   ? monthDay(dates[0])+' – '+monthDay(dates[6])
   : monthDay(dates[selectedWeekday])+' · '+weekdays[selectedWeekday];
 const returnButton=$('#agendaReturnLabel');
 const today=todayKey();
 returnButton.dataset.today=today;
 returnButton.hidden=inWeek?weekOffset===0:ymd(dates[selectedWeekday])===today;
 returnButton.textContent=inWeek?'回到本周':'回到本日';
 if(inWeek){
   const lessons=board?(board.rows||[]):agendaSchedule?[]:dates.flatMap(date=>S.items.filter(i=>courseOn(i,date)).map(i=>({...i,date:ymd(date)})));
   const grid=weekTimetable(dates,board,lessons);
   const groups=buckets.map(rows=>rows.filter(r=>!r.course)).map((rows,n)=>rows.length?'<section class="agenda-group">'+btn(weekdays[n]+' · '+(dates[n].getMonth()+1)+'月'+dates[n].getDate()+'日','agendaDay',n,'agenda-date')+rows.map(r=>r.html).join('')+'</section>':'').join('');
   updateMarkup($('#calTimetablePane'),(grid+(groups?'<h2 class="section-title week-heading">本周截止与日程</h2>'+groups:''))||box(empty('本周暂无安排')));
 }else{
   updateMarkup($('#dayStrip'),dates.map((d,n)=>'<button class="day-pill '+(n===selectedWeekday?'active':'')+'" data-a="day" data-id="'+n+'" aria-pressed="'+(n===selectedWeekday)+'"><div class="dow">'+weekdays[n]+'</div><div class="dom">'+d.getDate()+'</div><span class="dots">'+('<i></i>'.repeat(Math.min(3,buckets[n].length)))+'</span></button>').join(''));
   updateMarkup($('#timelineList'),buckets[selectedWeekday].map(r=>r.html).join('')||box(empty('当天暂无安排')));
 }
}
function itemTimes(i){
 const times=[];
 const task=i.kind==='task'||i.kind==='checklist';
 const at=plannedTime(i);
 const same=task&&i.due>0&&at&&Date.parse(at)===i.due;
 if(task && (at||i.planDate))times.push([same?'截止并提醒':'截止',at||i.planDate]);
 else if(i.kind==='event' && at){
   if(i.startAt)times.push(['开始',i.startAt]);
   if(i.endAt)times.push(['结束',i.endAt]);
 }else if(i.planDate)times.push(['日期',i.planDate]);
 else if(i.kind==='course')times.push(['上课',i.clock||courseSlot(i)]);
 else if(at)times.push(['计划',at]);
 if(i.due>0&&!same)times.push(['提醒',local(i.due)]);
 return times.map(([label,value])=>[label,value.replace('T',' ')]);
}
function extraction(i,id,saved){
 if(saved)return entryButton(i,icon('check')+'<span>已存入 · '+esc(i.title)+'</span>'+icon('chr'),'saved-strip');
 const title=`<button type="button" class="bare extract-title" data-a="editDraft" data-id="${id}" aria-label="微调：${esc(i.title)}">${esc(i.title)}</button>`;
 const timing=itemTimes(i).map(([label,value])=>`<span>${esc(label)} ${esc(value)}</span>`).join('');
 return `<div class="extract-card"><div class="extract-head"><span>待确认 · ${esc(i.category)}</span><span>${esc(kinds[i.kind]||i.kind)}</span></div>${title}<div class="extract-meta">${timing||'随时查看'}</div><div class="extract-actions">${btn(i.id?'确认更新':'存入','saveDraft',id,'extract-btn confirm')}${btn('微调','editDraft',id,'extract-btn secondary')}${btn('忽略','dismiss',id,'extract-btn secondary')}</div></div>`;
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
 if(S.earlier && S.messages.length<=chatLimit){
   const page=api('messagePage',{session:S.session,through:S.messages[0].id-1});
   for(const key of ['messages','attachments','links'])S[key]=page[key].concat(S[key]);
   S.earlier=page.earlier;
 }
 chatLimit+=50;
 renderChat();
 if(anchor?.isConnected)main.scrollTop+=anchor.getBoundingClientRect().top-top;
}
function composerSelection(label,action){
 return '<button type="button" class="tool-chip" data-a="'+action+'" aria-label="移除'+esc(label)+'"><span>'+esc(label)+'</span><span aria-hidden="true">×</span></button>';
}
function renderChat(pinToLatest=false){
 const historic=S.session!==S.currentSession;
 $('#chatComposer').hidden=historic;
 $('#historyFooter').hidden=!historic;
 $('#chatTitle').textContent=historic?'历史会话':S.text.active?'AI 对话':'本机速记';
 const localPending=S.drafts.filter(d=>d.session_id===S.session).length;
 updateMarkup($('#chatPending'),!historic&&S.drafts.length?`<div class="chat-pbar">${icon('layers')}<span>${S.drafts.length} 条待确认（本会话 ${localPending}）</span>${btn('批量确认','batchAll')}</div>`:'');
 $('#chatSuggestions').hidden=historic||S.busy||!!$('#input').value;
 const shared=!!S.options.modelSchedule;
 const contextButton=$('#chatSchedule');
 contextButton.hidden=historic;
 contextButton.dataset.shared=String(shared);
 contextButton.textContent=shared?(S.options.modelCalendar && S.calendarGranted?'日程 + 手机日历':'日程 · 已开启'):'日程 · 关闭';
 contextButton.setAttribute('aria-label','对话附上日程和课表，'+contextButton.textContent);
 const top=pinToLatest?0:main.scrollTop;
 const stick=pinToLatest||main.scrollHeight-top-main.clientHeight<70;
 updateMarkup($('#attachment'),(S.file?composerSelection('附件：'+S.file,'unfile'):'')+(replyTarget&&byId(replyTarget)?composerSelection('回复：'+byId(replyTarget).title,'unreply'):''));
 $('#attachment').hidden=!$('#attachment').childElementCount;
 const sendButton=$('.send-btn');
 sendButton.dataset.a=S.busy?'stop':'send';sendButton.dataset.id=String(S.turn||0);
 sendButton.setAttribute('aria-label',S.busy?'停止整理':'发送');updateMarkup(sendButton,icon(S.busy?'stop':'send'));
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
 if(S.earlier||S.messages.length>chatLimit)rows.push(['earlier',btn('查看更早的对话','earlier','','tool-chip')]);
 let previousDay='';
 for(const m of visible){
   const data=related.get(m.id), file=data.file, user=m.role==='user';
   const status=m.state==='pending'?`<div class="stage-status" role="status">${icon('clock')}<span>${esc(S.stage||'正在整理')}…</span>${m.id===S.turn?btn('停止','stop',m.id,'stage-stop'):''}</div>`:m.state!=='ok'?`<small>${esc(m.state)} ${(file?.missing?'':btn('重试','retry',m.id,'tool-chip'))}</small>`:'';
   const date=new Date(m.at), key=ymd(date), separator=m.at&&previousDay!==key?'<time class="message-date">'+esc((key===todayKey()?'今天':key)+' '+clock(date))+'</time>':'';
   previousDay=key;
   const html=`<article class="msg-row ${user?'user':'ai'}" id="msg-${m.id}">${separator}<div class="msg-bubble">${esc(m.body)}</div>${status}${file?(file.missing?btn((m.state==='ok'?'补选附件：':'补选并重试：')+file.name,'replaceFile',m.id,'tool-chip'):btn(file.name,'sourceFile',m.id,'tool-chip')+(user&&m.state!=='ok'&&m.state!=='pending'?btn('重新选文件并重试','replaceFile',m.id,'tool-chip'):'')):''}${data.drafts.map(d=>extraction(d.item,d.id,false)).join('')}${m.archive_turn?archiveSources(data.links):data.links.map(i=>extraction(i,0,true)).join('')}</article>`;
   rows.push([m.id,html]);
 }
 if(!rows.length)rows.push(['empty',`<div class="msg-row ai"><div class="msg-bubble">想整理什么？可以直接告诉我，也可以粘贴一段聊天记录。</div></div>`]);
 if(chatThrough)rows.push(['latest',btn('查看本会话最新消息','latestChat','','tool-chip')]);
 updateMessageRows(rows);
 main.scrollTop=stick?main.scrollHeight:top;
}

let aiSearch=false, searchTurn=0;
function archiveSources(items){
 if(!items.length)return '';
 return '<div class="archive-sources" aria-label="匹配的归档">'+items.map(i=>btn(i.title,'detail',i.id,'tool-chip')).join('')+'</div>';
}
const archivePageSize=40;
const moreArchive=$('#archiveMore');
let archiveShown=0, archiveFilterKey='', archiveItems=null;
const lastMarkup=new WeakMap();
function updateMarkup(node,html){
 if(lastMarkup.get(node)===html)return;
 node.innerHTML=html;
 lastMarkup.set(node,html);
}
function archiveCard(i){
 const checks=(i.checks||[]).map((c,n)=>`<button class="checklist-preview-item bare ${c.done?'completed':''}" data-a="subcheck" data-id="${i.id},${n}" aria-pressed="${!!c.done}"><span class="sub-box">${c.done?icon('check'):''}</span><span>${esc(c.text)}</span></button>`).join('');
 const kindIcon={task:'check',event:'cal',course:'book',note:'note',idea:'bulb',checklist:'listc',habit:'repeat'}[i.kind]||'note';
 const startOfWeek=day(-((day().getDay()+6)%7)).getTime();
 const group=!i.archivedAt?'旧版记录':i.archivedAt>=day().getTime()?'今天':i.archivedAt>=startOfWeek?'本周':'更早';
 return `<article class="archive-card" data-group="${group}" data-a="detail" data-id="${i.id}"><span class="kind-tile type-${esc(i.kind)}">${icon(kindIcon)}</span><div class="archive-body">${entryButton(i,esc(i.title),'bare archive-title')}${checks||`<div class="archive-preview">${esc((i.detail||'').slice(0,88))}${(i.detail||'').length>88?'…':''}</div>`}<div class="archive-meta"><span>${esc(kinds[i.kind])} · ${esc(i.category)}</span>${(i.tags||[]).map(t=>btn('#'+t,'tag',t,'tag-pill')).join('')}${sourcePill(i)}<span class="archive-date">${esc(i.archivedAt?stamp(i.archivedAt):timeLabel(i))}</span></div></div></article>`;
}
let pageRequest=0, loadingPage=false, archiveTimer, morePages=false, retainedCount=0, visibleRecords=[];
function requestArchivePage(id,params){Device.archivePage(id,JSON.stringify(params))}
function appendArchivePage(){
 if(loadingPage||!morePages)return;
 loadingPage=true;
 requestArchivePage(++pageRequest,{query:aiSearch?'':terms.trim(),category:cat,kind:type,tag,offset:archiveShown,revision:S.itemRevision});
}
function archiveResult(request,raw){
 if(request!==pageRequest)return;
 loadingPage=false;
 const page=JSON.parse(raw);
 if(page.stale){archiveFilterKey='';refresh();return;}
 if(page.error){notify(page.error);moreArchive.hidden=false;return;}
 const results=$('#results'), first=archiveShown===0;
 if(first&&(!retainedCount||!visibleRecords.length)){results.innerHTML='';visibleRecords=[];}
 let added='';
 for(const [n,item] of page.items.entries()){
   const pos=archiveShown+n,old=visibleRecords[pos];
   if(!old)added+=archiveCard(item);
   else if(old.id!==item.id || old.version!==item.version || (item.version==null && JSON.stringify(old)!==JSON.stringify(item)))results.children[pos].outerHTML=archiveCard(item);
   visibleRecords[pos]=item;
 }
 if(added)results.insertAdjacentHTML('beforeend',added);
 archiveShown+=page.items.length;
 if(!page.more||archiveShown>=retainedCount){
   while(results.children.length>archiveShown)results.lastElementChild.remove();
   visibleRecords.length=archiveShown;
 }
 if(first&&!archiveShown)results.innerHTML=box(empty(S.items.length?'没有符合条件的记录':'暂时没有归档记录'));
 morePages=page.more;moreArchive.hidden=!morePages;
 if(morePages&&archiveShown<retainedCount)appendArchivePage();
}
function renderArchiveResults(delay=0){
 const key=JSON.stringify([cat,type,tag,aiSearch?'':terms.trim(),todayKey()]);
 if(key===archiveFilterKey&&archiveItems===S.items)return;
 retainedCount=key===archiveFilterKey?archiveShown:0;
 archiveFilterKey=key;archiveItems=S.items;archiveShown=0;loadingPage=false;morePages=true;
 ++pageRequest;clearTimeout(archiveTimer);moreArchive.hidden=true;
 archiveTimer=null;
 if(delay)archiveTimer=setTimeout(()=>{archiveTimer=null;appendArchivePage()},delay);else appendArchivePage();
}
let observingArchive=false;
const archiveObserver='IntersectionObserver' in window?new IntersectionObserver(entries=>{
   if(tab==='archive'&&!moreArchive.hidden&&entries.some(entry=>entry.isIntersecting))appendArchivePage();
 },{root:$('#view-archive'),rootMargin:'320px 0px'}):null;
function renderArchive(){
 const input=$('#search');if(input.value!==terms)input.value=terms;
 $('#clearQuery').hidden=!terms;
 $('#searchMode').classList.toggle('active',!aiSearch);
 $('#searchMode').setAttribute('aria-pressed',String(!aiSearch));
 $('#aiSearchToggle').setAttribute('aria-pressed',String(aiSearch));
 const filter=$('.filter-button');
 const filters=[kinds[type],tag&&'#'+tag].filter(Boolean).join(' · ');
 filter.classList.toggle('active',!!filters);
 filter.setAttribute('aria-label',filters?'筛选，'+filters:'筛选');
 filter.lastChild.textContent=filters?'筛选 · '+[type,tag].filter(Boolean).length:'筛选';
 input.placeholder=aiSearch?'输入问题，按回车问 AI…':'搜索标题、正文或标签...';
 $('#aiSearchToggle').classList.toggle('active',aiSearch);

 updateMarkup($('#categoryChips'),[['','全部'],...categories().map(c=>[c,c])].map(([v,label])=>btn(label,'cat',v,'cat-chip'+(cat===v?' active':''))).join(''));
 const answer=$('#aiSearchAnswer');
 const pos=S.messages.findIndex(m=>m.id===searchTurn);
 const result=pos>=0?S.messages.find(m=>m.archive_turn===searchTurn):null;
 answer.hidden=!aiSearch||pos<0;
 if(!answer.hidden){
   const sources=result?S.links.filter(l=>l.message_id===result.id).map(l=>byId(l.item_id)).filter(Boolean):[];
   const body=result?.body||(S.messages[pos].state==='pending'?(S.stage||'正在检索归档…'):S.messages[pos].state);
   updateMarkup(answer,esc(body)+archiveSources(sources));
 }
 renderArchiveResults();
}
function draw(pinChat=false){
 const dark=S.options.theme==='dark'||(S.options.theme!=='light'&&S.systemDark);
 document.documentElement.dataset.theme=dark?'dark':'light';
 document.documentElement.dataset.motion=S.reduceMotion?'reduce':'normal';
 if(lastTheme!==dark){api('theme',{dark});lastTheme=dark;}
 for(const el of document.querySelectorAll('.view'))el.classList.toggle('active',el.id==='view-'+tab);
 if(tab==='settings'||tab==='archive')$('#view-'+tab+' .record-count').textContent=S.items.length+' 条记录 · 本机保存';
 if(tab==='settings')updateMarkup($('#settingsContainer'),settings());
 else if(tab==='chat')renderChat(pinChat);
 else ({today:renderToday,archive:renderArchive,course:renderCalendar})[tab]();
 if(archiveObserver && observingArchive!==(tab==='archive')){
   observingArchive=tab==='archive';
   if(observingArchive)archiveObserver.observe(moreArchive);
   else archiveObserver.disconnect();
 }
 const nav=$('#bottomNav');
 const navMode=S.options.navSchedule!==false?'with-course':'standard';
 if(nav.dataset.mode!==navMode){
   nav.innerHTML=Object.entries(tabs).filter(([k])=>k!=='course'||S.options.navSchedule!==false).map(([k,label])=>`<button class="nav-item" data-a="nav" data-id="${k}" aria-label="${esc(label)}"><span class="nav-icon">${icon(navIcons[k])}</span><span>${esc(label)}</span><span class="nav-indicator" hidden></span></button>`).join('');
   nav.dataset.mode=navMode;
 }
 for(const button of nav.children){
   const selected=button.dataset.id===tab;
   const key=button.dataset.id, badge=button.querySelector('.nav-indicator');
   const pending=key==='chat'?S.drafts.length:0, warning=key==='settings'&&S.exact===false;
   badge.hidden=!pending&&!warning;
   badge.className='nav-indicator '+(warning?'nav-dot':'nav-badge');
   badge.textContent=pending?String(pending):'';
   button.setAttribute('aria-label',tabs[key]+(pending?'，'+pending+' 条待确认':warning?'，准时提醒未授权':''));
   button.classList.toggle('active',selected);
   const current=selected?'page':'false';
   if(button.getAttribute('aria-current')!==current)button.setAttribute('aria-current',current);
 }
}
