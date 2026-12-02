// Adapt the prototype's in-memory examples to the release app's view model.
// The test never persists them or invokes the network.
function previewData(reference) {
  // The reference screen shows Tuesday at 15:30. Use the same local time for dynamic labels.
  const RealDate = window.Date;
  const instant = new RealDate(2026,11,1,15,30).getTime();
  window.Date = class extends RealDate {
    constructor(...args) { super(...(args.length ? args : [instant])); }
    static now() { return instant; }
  };
  const liveRefresh = refresh;
  refresh = () => {};
  selectedWeekday = (day().getDay()+6)%7;
  window.restoreAuditClock = () => {
    restoreArchiveRequest();
    window.Date = RealDate;
    refresh = liveRefresh;
    delete S.itemRevision;
    selectedWeekday = (day().getDay()+6)%7;
  };
  const at = (offset, time) => {
    const date = day(offset);
    const [hour, minute] = time.split(':').map(Number);
    date.setHours(hour, minute);
    return date.getTime();
  };
  const items = reference.items.map((i,n) => ({
    id:n+1, kind:i.type==='todo'?'task':i.type, title:i.title, detail:i.contentMd,
    source:1, category:i.category, tags:i.tags.map(t=>t.slice(1)), done:i.done,
    checks:i.checklist, due:i.due.startsWith('今日')?at(0,i.due.slice(-5)):0
  }));
  const archiveIds=items.map(i=>i.id);
  items.push(...reference.overdue.map((i,n)=>({id:20+n,kind:'task',title:i.title,category:i.category,due:at(-1,'23:59')})));
  items.push(...reference.courses.map((c,n)=>({id:31+n,kind:'course',title:c.name,category:'学习/课程',
    location:c.loc,teacher:c.teacher,weekday:c.weekday,period:c.start,periodEnd:c.end,clock:c.time.slice(0,5),parity:c.weekType,firstWeek:1,lastWeek:16})));
  for(const [n,h] of reference.habits.entries()){
    const logs=Array.from({length:h.streak},(_,k)=>ymd(day(-k-(h.done?0:1))));
    items.push({id:51+n,kind:'habit',title:h.name,category:'习惯',logs});
  }
  const msgs=reference.messages.map((m,n)=>({id:n+1,role:m.role==='ai'?'assistant':'user',body:m.text,state:'ok'}));
  const cards=reference.messages[1].cards;
  const savedId=80;
  const saved={id:savedId,title:cards[1].title,kind:'idea',category:cards[1].category,detail:'',source:1};
  items.push(saved);
  const monday=day(-((day().getDay()+6)%7)-13*7);
  S={...S,nativeTimetable:false,items,messages:msgs,attachments:[],drafts:[{id:1,reply:2,item:{kind:'task',title:cards[0].title,category:cards[0].category,due:at(3,'20:00')}}],
    links:[{message_id:2,item_id:savedId}],busy:false,file:'',text:{...S.text,active:true,model:'DeepSeek-V3'},
    categoryDefs:reference.categories.slice(1).map(name=>({name})),options:{...S.options,theme:'light',navSchedule:true,homeCourse:false,semester:ymd(monday),habits:true}};
  window.auditArchiveIds=archiveIds;
  window.auditItems=items;
}
