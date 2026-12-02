const prefix='截止回归·';
for(const i of S.items.filter(i=>i.title.startsWith(prefix)))api('remove',{id:i.id});
function add(title,fields){
 api('edit',{item:{kind:'task',category:'工作',title:prefix+title,...fields}});
}
add('旧格式',{startAt:'2001-01-02T10:25'});
add('仅日期',{kind:'checklist',planDate:'2001-01-03',checks:[{text:'核对',done:false}]});
add('仅提醒',{due:Date.parse('2001-01-04T11:15')});
add('定时',{endAt:'2001-01-06T16:30',due:Date.parse('2001-01-01T09:15')});
add('已完成',{endAt:'2000-01-01T12:30',done:true});
refresh();
