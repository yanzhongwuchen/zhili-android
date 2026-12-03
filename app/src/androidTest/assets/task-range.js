function expect(value,reason){if(!value)throw Error(reason);}
function click(selector){const el=$(selector);expect(el&&!el.hidden,'Missing '+selector);el.click();}
function choose(mode){click('[data-a=taskRange][data-id='+mode+']');}
function slice(start,end){
  choose('custom');
  const form=$('#sheetForm');
  form.elements.rangeStart.value=start;
  form.elements.rangeEnd.value=end;
  form.requestSubmit();
}
function ids(){return [...document.querySelectorAll('.range-task-open')].map(b=>Number(b.dataset.id));}
function row(item){return $('.range-task-open[data-id="'+item.id+'"]');}
click('#bottomNav [data-id=course]');
click('[data-a=mode][data-id=tasks]');
expect($('#view-course .week-nav').hidden && $('#calTimelinePane').hidden,'old calendar controls hidden');
const original=S.items;
const monday=day(-(day().getDay()+6)%7),sun=new Date(monday);
sun.setDate(sun.getDate()+6);
const next=ymd(new Date(nextMidnight(sun)));
const week=taskRangeDates();
expect(week.start===ymd(monday)&&week.end===ymd(sun),'local Monday through Sunday');
expect(taskRangeDates(new Date(2027,0,1)).start==='2026-12-28','week crosses year');
const monthly=Object.assign({},S,{items:[]});
S=monthly;
const base={kind:'task',done:false,category:'学习',title:'任务'};
S.items=[
  {...base,id:1,title:'整理本周实验数据',planDate:week.start},
  {...base,id:2,title:'交实验报告',kind:'checklist',endAt:week.end+'T23:59:59',due:day(-30).getTime()},
  {...base,id:3,planDate:next},
  {...base,id:4,done:true,planDate:week.start},
  {...base,id:5,kind:'event',startAt:week.start+'T12:00'},
  {...base,id:6},
  {...base,id:7,title:'与导师确认选题时间',due:Date.parse(week.start+'T09:15')},
  {...base,id:8,title:'核对项目材料',startAt:week.end+'T18:00'},
  {...base,id:9,endAt:next+'T00:00',due:Date.parse(week.start+'T08:30')}
];
renderRangeTasks();
expect(ids().join(',')==='1,7,8,2','week eligibility, sorted deadlines, reminder precedence');
expect(row(S.items[6]).textContent.includes('提醒')&&!row(S.items[1]).textContent.includes('提醒'),'reminder labels');
choose('month');
const leap=taskRangeDates(new Date(2028,1,29)),dec=taskRangeDates(new Date(2027,11,31));
expect(leap.start==='2028-02-01'&&leap.end==='2028-02-29'&&dec.end==='2027-12-31','month boundaries');
const month=taskRangeDates();
const wanted=S.items.filter(i=>!i.done && ['task','checklist'].includes(i.kind)&&moment(i) &&
  ymd(new Date(moment(i)))>=month.start && ymd(new Date(moment(i)))<=month.end);
expect(ids().length===wanted.length&&wanted.every(i=>ids().includes(i.id)),'month filters local data');
slice(next,week.end);
expect(sheet.open&&taskRangeMode==='month','reversed range rejected');
goBack();
expect(taskRangeMode==='month','cancel keeps chosen filter');
slice(week.end,week.end);
expect(!sheet.open&&ids().join(',')==='8,2','single day includes last second');
click('[data-a=newAgenda]');
expect($('#sheetForm').elements.planDate.value===week.end,'creation defaults inside range');
goBack();
slice('2027-12-31','2028-01-01');
expect(!ids().length&&$('#rangeTaskList').textContent.includes('没有待办'),'empty cross-year range');
choose('week');
for(let n=0;n<55;n++)S.items.push({...base,id:100+n,planDate:week.start});
renderRangeTasks();
expect(ids().length===40&&!$('#moreRangeTasks').hidden,'page size');
click('#moreRangeTasks');
expect(ids().length===59&&$('#moreRangeTasks').hidden,'all rows reachable');
S.items=S.items.slice(0,9);
const demo=S.items;
S.items=original;
const title='时段勾选验收 '+Date.now();
api('edit',{item:{title,kind:'task',category:'生活',planDate:'2096-02-29'}});
refresh();
const saved=S.items.find(i=>i.title===title);
expect(saved,'saved dated task');
try {
  slice('2096-02-29','2096-02-29');
  row(saved).click();
  expect(sheet.open&&$('#sheetForm').elements.title.value===title,'open original record');
  goBack();
  click('.range-task-check[data-id="'+saved.id+'"]');
  expect(!row(saved)&&byId(saved.id).done,'completion is persisted');
}finally{api('remove',{id:saved.id});refresh();}
click('[data-a=mode][data-id=day]');
expect(!$('#calTimelinePane').hidden&&$('#agendaTasksPane').hidden,'day restored');
click('[data-a=mode][data-id=week]');
expect(!$('#calTimetablePane').hidden&&!$('#view-course .week-nav').hidden,'week restored');
click('[data-a=mode][data-id=tasks]');
S.items=demo;
choose('week');
expect(document.documentElement.scrollWidth<=innerWidth+1,'page overflow');
for(const cell of document.querySelectorAll('.range-task-open time')){
  expect(cell.getBoundingClientRect().right<=innerWidth,'time overflow');
}
return JSON.stringify({pass:true,width:innerWidth,rows:ids().length});
