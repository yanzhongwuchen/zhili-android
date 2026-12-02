if(!['1.1.7','1.2.0'].includes(S.version))throw Error('Unsupported fixture version');
const base={category:'学习/课程',detail:'',due:0,done:false};
for(const i of S.items.filter(i=>i.title.startsWith('智理整合验收')))api('remove',{id:i.id});
api('edit',{item:{...base,title:'智理整合验收旧待办',kind:'task',startAt:todayKey()+'T16:35'}});
api('edit',{item:{...base,title:'智理整合验收课程',kind:'course',weekday:day().getDay()||7,period:1,periodEnd:2,firstWeek:1,lastWeek:53,parity:'all'}});
refresh();
