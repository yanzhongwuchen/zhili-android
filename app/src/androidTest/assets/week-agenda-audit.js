const expect=(value,label)=>{if(!value)throw Error(label)};
const host=$('#weekBoard'), headings=()=>host.querySelectorAll('.day-heading'), cards=()=>host.querySelectorAll('.week-course');
const columns=n=>expect(headings().length===n&&host.querySelectorAll('.week-column').length===n,'显示 '+n+' 天');
function mode(key){
 nav('settings');const el=$('[data-a=weekendDisplay][data-id='+key+']');el.click();
 expect(api('state').options.weekendDisplay===key,'保存周末选项 '+key);
 nav('course');action('mode','week');
}
expect(S.build===30&&S.version==='1.2.17'&&S.items.some(i=>i.title==='核对实验报告')&&S.items.some(i=>i.title==='归还参考书')&&S.options.homeCourse,'旧版事项和设置');
for(const item of S.items.filter(i=>i.title.startsWith('周行程验收·')))api('remove',{id:item.id});
refresh();mode('show');openAgenda(todayKey(),'');action('mode','week');columns(7);
const monday=day(-(day().getDay()+6)%7), board=readOverview(monday,7,'',{days:7});
expect(board?.rows?.length&&board.bands.filter(b=>b.number).length>0,'旧版课程与当前作息');
for(const b of board.bands.filter(b=>b.number)){
 expect(Array.from(host.querySelectorAll('.axis-tick')).some(t=>t.innerText.includes(weekClock(b.start))&&t.innerText.includes(weekClock(b.end))),'节次起止 '+b.number);
}
expect(Array.from(cards()).some(b=>b.textContent.includes('数据结构')||b.textContent.includes('高等数学')),'旧版课程显示');
const onBreak=ymd(monday)+'T', breaks=['06:10','06:45'];
const morning=breaks.map((t,i)=>add('早间'+i,{startAt:onBreak+t,endAt:onBreak+t.slice(0,3)+(i?'55':'20')}));
const early=morning.map(i=>host.querySelector('.week-column [data-id="'+i.id+'"]'));
expect(early.every(Boolean)&&early[0].getBoundingClientRect().bottom<=early[1].getBoundingClientRect().top,'课前两个独立钟点各自显示');
for(const i of morning)api('remove',{id:i.id});refresh();
const weekStart=day(700-(day().getDay()+6)%7);
const dates=Array.from({length:7},(_,n)=>{const d=new Date(weekStart);d.setDate(d.getDate()+n);return ymd(d)});
window.auditWeekend=dates[6];
function showFar(){openAgenda(dates[0],'');action('mode','week')}
function add(name,fields){
 const title='周行程验收·'+name;api('edit',{item:{title,kind:'event',category:'生活',...fields}});refresh();
 return S.items.find(i=>i.title===title);
}
mode('auto');showFar();columns(5);expect(!cards().length&&host.querySelector('.axis-tick'),'整周无课无事项');
const item=add('图书馆还书',{startAt:dates[5]+'T21:30',endAt:dates[5]+'T22:00'});
columns(7);expect(cards().length===1&&host.querySelectorAll('.week-column')[5].querySelector('button'),'仅周六有日程');
api('edit',{item:{...item,startAt:dates[6]+'T21:30',endAt:dates[6]+'T22:00'}});refresh();columns(7);
const sun=host.querySelectorAll('.week-column')[6].querySelector('button');
expect(cards().length===1&&sun.getBoundingClientRect().height>26&&sun.getAttribute('aria-label').includes('21:30'),'仅周日有日程并显示晚间');
sun.click();expect(sheet.open&&$('#sheetForm').elements.title.value===item.title,'打开日程详情');closeSheet();
mode('hide');columns(5);expect(!cards().length,'强制隐藏有安排的周末');mode('show');columns(7);mode('auto');
const second=add('读书小组',{startAt:dates[6]+'T21:30',endAt:dates[6]+'T22:00'});
const cluster=host.querySelector('[data-a=weekCluster]');expect(cluster,'重叠卡片');cluster.click();
expect(sheet.open&&sheet.textContent.includes('图书馆还书')&&sheet.textContent.includes('读书小组'),'重叠事项选择');
sheet.querySelector('[data-a=detail][data-id="'+second.id+'"]').click();expect($('#sheetForm').elements.title.value===second.title,'选择重叠详情');closeSheet();
api('remove',{id:second.id});refresh();
const overnight=add('夜读',{startAt:dates[4]+'T23:40',endAt:dates[5]+'T00:20'});
const inDay=(n,id)=>host.querySelectorAll('.week-column')[n].querySelector('[data-id="'+id+'"]');
expect(inDay(4,overnight.id)&&inDay(5,overnight.id),'跨午夜分到两天');
api('edit',{item:{...overnight,endAt:dates[5]+'T00:00'}});refresh();
expect(inDay(4,overnight.id)&&!inDay(5,overnight.id),'午夜结束不占次日');
const all=add('全天待办',{kind:'task',planDate:dates[1]});
expect(host.querySelector('.all-day-strip [data-id="'+all.id+'"]'),'全天待办');
for(const id of [all.id,overnight.id])api('remove',{id});refresh();
headings()[6].click();expect(calendarMode==='day'&&$('#timelineList').textContent.includes('图书馆还书'),'日期进入单日');
action('mode','tasks');expect(!$('#agendaTasksPane').hidden,'待办入口');action('mode','week');
action('shift',1);columns(5);action('shift',-1);columns(7);
const free=document.createElement('div'),weekDates=dates.map(s=>new Date(s+'T00:00'));
renderWeekGrid(free,weekDates,null,weekJournal(weekDates),'auto');
expect(free.textContent.includes('21:00')&&free.querySelectorAll('.week-course').length===1,'没有课表时使用小时轴');
api('edit',{item:{...S.items.find(i=>i.id===item.id),title:'图书馆还书'}});refresh();
window.weekAuditItem=item.id;
window.weekIconMetrics=()=>JSON.stringify(Array.from(document.querySelectorAll('#view-course .page-title,#view-course .page-header button,#view-course .page-header .ic,#view-course .week-nav .ic,#bottomNav .ic')).map(el=>{
 const r=el.getBoundingClientRect(),c=getComputedStyle(el);
 if(el.matches('.ic'))expect(r.width===22&&r.height===22&&parseFloat(c.strokeWidth)===1.8,'图标尺寸和线宽 '+JSON.stringify([el.parentNode.className,r.width,r.height,c.strokeWidth]));
 return [r.width,r.height,c.fontSize,c.strokeWidth];
}));
return '1.2.16 data, native section times, empty week, Sat/Sun auto, forced modes, conflicts and details, overnight, all-day, hourly fallback and navigation passed';
