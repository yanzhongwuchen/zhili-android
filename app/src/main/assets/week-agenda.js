'use strict';

const secondsOf = date => date.getHours()*3600 + date.getMinutes()*60 + date.getSeconds();
function secondsAt(clockText){
 if(!clockText)return null;
 const [hour,minute,second=0]=clockText.split(':').map(Number);
 return Number.isFinite(hour+minute+second)?hour*3600+minute*60+Math.floor(second):null;
}
function weekClock(second){
 return pad(Math.floor(second/3600))+':'+pad(Math.floor(second%3600/60));
}

// A point has a one-second layout interval. An event ending at midnight stays on the preceding date.
function weekTimeRange(item,date){
 if(item.kind==='course'){
   const start=secondsAt(item.clock),end=secondsAt(item.endClock);
   return start===null?null:[start,Math.max(start+1,end??start+1)];
 }
 if(item.planDate&&!plannedTime(item))return null;
 const span=agendaSpan(item);
 if(!span)return null;
 const from=date.getTime(),to=nextMidnight(date);
 if(span.first<=from&&span.last>=to-1)return null;
 const start=span.first<=from?0:secondsOf(new Date(span.first));
 const end=span.last>=to-1?86400:secondsOf(new Date(span.last+1));
 return [start,Math.min(86400,Math.max(start+1,end))];
}

function weekJournal(dates){
 const days=dates.map(()=>[]);
 const first=dates[0].getTime(),limit=nextMidnight(dates[6]);
 for(const item of S.items){
   if(item.kind==='course')continue;
   const span=agendaSpan(item);
   if(!overlaps(span,first,limit))continue;
   for(let d=0;d<7;d++){
     if(overlaps(span,dates[d].getTime(),d===6?limit:dates[d+1].getTime()))
       days[d].push(agendaRow(item,[],dates[d]));
   }
 }
 return days;
}

function hourlyBands(ranges){
 let first=8,last=18;
 if(ranges.length){
   const earliest=ranges.reduce((v,r)=>Math.min(v,r[0]),86400);
   const latest=ranges.reduce((v,r)=>Math.max(v,r[1]),0);
   first=Math.max(0,Math.min(20,Math.floor(earliest/3600)-1));
   last=Math.min(24,Math.max(first+4,Math.ceil(latest/3600)+1));
 }
 return Array.from({length:last-first},(_,i)=>({
   start:(first+i)*3600,end:(first+i+1)*3600,units:1,hour:true
 }));
}

function weekAxis(bands,entries){
 const ranges=entries.map(row=>row.range).filter(Boolean);
 const source=bands?.length?bands:hourlyBands(ranges);
 let height=0;
 const tracks=source.flatMap(band=>{
   const gap=!band.number&&!band.hour;
   const hits=gap?ranges.filter(r=>r[0]<band.end&&r[1]>band.start):[];
   // Separate appointments in a long break (for example lunch and an afternoon reminder).
   const spans=[];
   for(const [start,end] of hits.map(([a,b])=>[Math.max(a,band.start),Math.min(b,band.end)]).sort((a,b)=>a[0]-b[0])){
     const last=spans[spans.length-1];
     if(last&&start<last[1])last[1]=Math.max(last[1],end);
     else spans.push([start,end]);
   }
   if(!spans.length){
     const track={...band,top:height,times:''};
     height+=band.units;
     return track;
   }
   return spans.map(([start,end],n)=>{
     const units=Math.max(.82,band.units/spans.length);
     const times=weekClock(start)+(weekClock(start)===weekClock(end)?'':'\n'+weekClock(end));
     const track={...band,start:n?(spans[n-1][1]+start)/2:band.start,
       end:n+1<spans.length?(end+spans[n+1][0])/2:band.end,top:height,units,times};
     height+=units;
     return track;
   });

 });
 function position(t){
   for(const b of tracks){
     if(t<=b.start)return b.top;
     if(t<b.end)return b.top+b.units*(t-b.start)/(b.end-b.start);
   }
   return height;
 }
 return {tracks,height,position};
}

function entryRange(row,tracks){
 if(row.range||!row.course)return row.range;
 const a=tracks.find(t=>t.number===row.item.period);
 const b=tracks.find(t=>t.number===(row.item.periodEnd||row.item.period));
 return a&&b?[a.start,b.end]:null;
}

function weekText(row,range){
 if(!range)return row.course?courseSlot(row.item):'全天';
 const start=weekClock(range[0]),end=weekClock(range[1]);
 return end===start?start:start+'–'+end;
}
function positionCards(rows,axis){
 const untimed=[],placed=[];
 for(const row of rows){
   const range=entryRange(row,axis.tracks);
   if(!range){untimed.push({row,range});continue;}
   const gap=axis.tracks.find(b=>!b.hour&&!b.number&&range[0]>=b.start&&range[1]<=b.end);
   let top=gap?gap.top:axis.position(range[0]);
   let bottom=gap?gap.top+gap.units:axis.position(range[1]);
   // Keep very short reminders legible while keeping consecutive sections separate.
   if(bottom-top<.72){
     const band=axis.tracks.find(b=>range[0]>=b.start&&range[0]<b.end);
     const limit=band?band.top+band.units:axis.height;
     top=Math.max(0,Math.min(top,limit-.72));
     bottom=Math.min(axis.height,Math.max(bottom,top+.72));
   }
   placed.push({row,range,top,bottom});
 }
 placed.sort((a,b)=>a.top-b.top||a.range[0]-b.range[0]);
 const groups=[];
 for(const p of placed){
   const last=groups[groups.length-1];
   if(last&&p.top<last.bottom-.0001){
     last.cards.push(p);last.bottom=Math.max(last.bottom,p.bottom);
   }else groups.push({top:p.top,bottom:p.bottom,cards:[p]});
 }
 return {untimed,groups};
}

function weekCard(cards,date){
 const {row,range}=cards[0],item=row.item;
 const more=cards.length-1;
 const button=document.createElement('button');
 button.type='button';
 button.className='week-course '+(row.course?accentClass(item):item.kind==='event'?'week-event':'week-task');
 if(item.done)button.classList.add('finished');
 button.dataset.a=more?'weekCluster':'detail';
 button.dataset.id=more?JSON.stringify({ids:cards.map(c=>c.row.item.id),date:ymd(date)}):item.id;
 button.dataset.date=ymd(date);
 const time=weekText(row,range);
 const secondary=more?'共 '+cards.length+' 项':row.course?(item.location||time):range?weekClock(range[0]):time;
 button.innerHTML='<b>'+esc(item.title)+'</b><small>'+esc(secondary)+'</small>';
 button.setAttribute('aria-label',weekdays[(date.getDay()+6)%7]+' '+time+' '+item.title+(more?'，共 '+cards.length+' 项':'')+(item.done?'，已完成':''));
 return button;
}
function openWeekCluster({ids,date}){
 const localDate=new Date(date+'T00:00');
 const rows=ids.map(byId).filter(Boolean).map(item=>{
   const row=agendaRow(item,[],localDate);
   const subtitle=[weekText(row,row.range),item.location||item.category].filter(Boolean).join(' · ');
   return setting(item.title,subtitle,'detail',item.id,null,'查看 ›');
 });
 modal('同一时段的安排',rows.join(''));
}

let paintedWeek;
function renderWeekGrid(host,dates,board,buckets,mode){
 const today=todayKey();
 if(paintedWeek?.grid===host.firstElementChild&&paintedWeek?.buckets===buckets&&paintedWeek.mode===mode&&paintedWeek.today===today)return;
 const columns=mode==='hide'||(mode==='auto'&&!buckets[5].length&&!buckets[6].length)?5:7;
 const days=buckets.slice(0,columns);
 const entries=days.flat();
 const hasCourses=entries.some(row=>row.course);
 const axis=weekAxis(hasCourses?board?.bands:null,entries);
 const content=days.map(rows=>positionCards(rows,axis));
 const grid=document.createElement('div');
 grid.className='week-grid'+(axis.tracks[0]?.hour?' hourly-grid':'');
 grid.setAttribute('role','group');
 grid.setAttribute('aria-label','周行程');
 grid.style.setProperty('--week-days',columns);
 grid.style.setProperty('--week-units',axis.height);
 const header=document.createElement('div');
 header.className='week-grid-row week-head';
 header.innerHTML='<span class="axis-caption">时间</span>'+days.map((_,n)=>{
   const d=dates[n],current=ymd(d)===today;
   return `<button type="button" class="day-heading ${current?'current-day':''}" data-a="agendaDay" data-id="${n}" aria-label="${ymd(d)} ${weekdays[n]}，查看单日"><b>${weekdays[n]}</b><small>${d.getMonth()+1}/${d.getDate()}</small></button>`;
 }).join('');
 grid.append(header);
 if(content.some(c=>c.untimed.length)){
   grid.classList.add('with-all-day');
   const strip=document.createElement('div');
   strip.className='week-grid-row all-day-strip';
   strip.innerHTML='<span class="axis-caption">全天</span>';
   content.forEach((c,d)=>{
     const cell=document.createElement('div');
     c.untimed.forEach(entry=>cell.append(weekCard([entry],dates[d])));
     strip.append(cell);
   });
   grid.append(strip);
 }
 const body=document.createElement('div');
 body.className='week-grid-row week-body';
 const ruler=document.createElement('div');
 ruler.className='week-ruler';
 for(const band of axis.tracks){
   const tick=document.createElement('div');
   tick.className='axis-tick';
   tick.style.flexGrow=band.units;
   if(band.number)tick.innerHTML='<b>'+esc(band.label||band.number)+'</b><small>'+weekClock(band.start)+'<br>'+weekClock(band.end)+'</small>';
   else if(band.hour||band.times)tick.innerHTML='<small>'+esc(band.hour?weekClock(band.start):band.times)+'</small>';
   ruler.append(tick);
 }
 body.append(ruler);
 content.forEach((c,d)=>{
   const column=document.createElement('div');
   column.className='week-column'+(ymd(dates[d])===today?' current-day':'');
   column.setAttribute('role','group');column.setAttribute('aria-label',weekdays[d]+' '+ymd(dates[d]));
   for(const group of c.groups){
     const b=weekCard(group.cards,dates[d]);
     b.style.top='calc('+100*group.top/axis.height+'% + 2px)';
     b.style.height='calc('+100*(group.bottom-group.top)/axis.height+'% - 4px)';
     column.append(b);
   }
   body.append(column);
 });
 grid.append(body);
 host.replaceChildren(grid);
 paintedWeek={grid,buckets,mode,today};
}
