'use strict';

let taskRangeMode='week', customTaskRange=null;
const rangeTaskPage=40;
let rangeTaskLimit=rangeTaskPage;

function taskRangeDates(today=day()){
  if(taskRangeMode==='custom')return customTaskRange;
  const start=new Date(today),end=new Date(today);
  if(taskRangeMode==='month'){
    start.setDate(1);
    end.setMonth(end.getMonth()+1,0);
  }else{
    start.setDate(start.getDate()-(start.getDay()+6)%7);
    end.setTime(start.getTime());
    end.setDate(end.getDate()+6);
  }
  return {start:ymd(start),end:ymd(end)};
}

function newRangeTaskDate(){
  const {start,end}=taskRangeDates(), today=todayKey();
  return today<start?start:today>end?end:today;
}

function chooseTaskRange(mode){
  if(mode!=='custom'){
    taskRangeMode=mode;
    rangeTaskLimit=rangeTaskPage;
    renderRangeTasks();
    return;
  }
  const initial=customTaskRange||taskRangeDates();
  const dates=field('开始日期',input('rangeStart',initial.start,'date','required max="9999-12-31"'))+
    field('结束日期',input('rangeEnd',initial.end,'date','required max="9999-12-31"'));
  modal('自选时段',dates,saveButton('查看待办'),form=>{
    const start=form.get('rangeStart'),end=form.get('rangeEnd');
    if(end<start)throw Error('结束日期须等于或晚于开始日期');
    customTaskRange={start,end};
    taskRangeMode='custom';
    rangeTaskLimit=rangeTaskPage;
    closeSheet();
    renderRangeTasks();
  });
}

function renderRangeTasks(){
  const today=day();
  const todayDate=ymd(today);
  const {start,end}=taskRangeDates(today);
  const from=new Date(start+'T00:00'),through=new Date(end+'T00:00');
  const until=nextMidnight(through);
  const tasks=[];
  for(const item of S.items){
    if(item.done || (item.kind!=='task' && item.kind!=='checklist'))continue;
    const at=moment(item);
    if(at && at>=from.getTime() && at<until)tasks.push({item,at});
  }
  tasks.sort((a,b)=>a.at-b.at || a.item.id-b.item.id);
  for(const chip of document.querySelectorAll('[data-a=taskRange]')){
    const active=chip.dataset.id===taskRangeMode;
    chip.classList.toggle('active',active);
    chip.setAttribute('aria-pressed',String(active));
  }
  function shortDate(date){
    const year=date.getFullYear()===today.getFullYear()?'':date.getFullYear()+'/';
    return year+(date.getMonth()+1)+'/'+date.getDate();
  }
  $('#taskDates').dataset.today=todayDate;
  $('#taskDates').textContent=start===end?shortDate(from):shortDate(from)+' – '+shortDate(through);
  $('#taskCount').textContent=tasks.length+' 项待办';
  const rows=tasks.slice(0,rangeTaskLimit).map(({item,at})=>{
    const date=new Date(at),deadline=plannedTime(item);
    const reminder=!deadline && !item.planDate;
    const dateLabel=ymd(date)===todayDate?'今天':shortDate(date);
    const when=(reminder?'提醒 ':'')+dateLabel+(deadline || reminder?' '+clock(date):'');
    const title=esc(item.title);
    const open=entryButton(item,'<span class="range-task-title">'+title+'</span><time datetime="'+(deadline || reminder?local(at):ymd(date))+'">'+when+'</time>','bare range-task-open');
    return '<div class="range-task-row"><button class="bare range-task-check" data-a="toggle" data-id="'+item.id+'" aria-label="完成：'+title+'"></button>'+open+'</div>';
  });
  updateMarkup($('#rangeTaskList'),rows.join('')||empty('这个时段没有待办'));
  $('#moreRangeTasks').hidden=tasks.length<=rangeTaskLimit;
}
