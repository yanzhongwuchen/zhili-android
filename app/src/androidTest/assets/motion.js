// All test records live in the installed WebView's memory.
(async () => {
 const out={visits:[],modalOpen:[],modalClose:[],scroll:[],reusedCards:0,reusedSettings:0};
 const frame=()=>new Promise(requestAnimationFrame);
 const sleep=ms=>new Promise(resolve=>setTimeout(resolve,ms));
 const check=(condition,message)=>{if(!condition)throw Error(message)};
 async function trace(action,target){
   const start=await frame(); action();
   let prior=start;
   do {
     const now=await frame();
     target.push(Math.round(now-prior));
     prior=now;
   } while(prior-start<240);
 }
 try {
   S={...S,nativeTimetable:false,items:Array.from({length:1200},(_,i)=>({
     id:i+1,version:1,title:'模拟记录 '+i,category:'分类'+i%4,kind:'note',detail:'合成测试文本 '.repeat(12),tags:['资料']
   }))};
   nav('settings'); await sleep(180);
   for(let i=0;i<9;i++){
     const prior=$('#results .archive-card'),setting=$('#settingsContainer button');
     await frame(); const start=performance.now(); nav('archive'); void $('#results').offsetHeight;
     if(i)out.visits.push(performance.now()-start);
     if(prior && prior===$('#results .archive-card'))out.reusedCards++;
     await sleep(150); nav('settings');
     if(setting===$('#settingsContainer button'))out.reusedSettings++;
     await sleep(150);
   }
   nav('archive'); await sleep(180);
   const archive=$('#view-archive');
   for(let i=0;i<11;i++)action('moreArchive');
   for(let i=0;i<23;i++){
     const t=await frame();archive.scrollTop=i*65;
     out.scroll.push(Math.round(await frame()-t));
   }
   const position=archive.scrollTop;
   nav('settings'); nav('archive');
   out.scrollDrift=Math.abs(archive.scrollTop-position);
   archive.scrollTop=0;
   const input=$('#search');
   for(const term of ['1199','不存在','']){
     input.value=term;input.dispatchEvent(new Event('input',{bubbles:true}));
     while(archiveTimer||loadingPage)await frame();
     check(term==='不存在'?!$('#results .archive-card'):!!$('#results .archive-card'),'search '+term);
   }
   const record=S.items[0];
   for(let i=0;i<3;i++){
     await trace(()=>detail(record.id),out.modalOpen);
     check(sheet.open,'opened');
     await trace(closeSheet,out.modalClose);
     check(!sheet.open,'logical dismissal');
     const deadline=performance.now()+650;
     while(getComputedStyle(sheet).display!=='none' && performance.now()<deadline)await frame();
     check(getComputedStyle(sheet).display==='none','exit settled');
   }
   detail(record.id);await sleep(210);closeSheet();void sheet.offsetWidth;
   out.drawsExit=getComputedStyle(sheet).display!=='none';
   out.hitAfterClose=sheet.contains(document.elementFromPoint(innerWidth/2,innerHeight-35));
   detail(2);await sleep(230);
   check(sheet.open && sheet.querySelector('[name=title]').value==='模拟记录 1','reopened');
   closeSheet();await sleep(180);
   const second=$('#results').children[1];
   S={...S,items:S.items.map((item,index)=>index===0?{...item,version:2,title:'修改后的标题'}:{...item})};
   draw();check($('#results .archive-title').textContent==='修改后的标题','updated data');
   out.reduced=S.reduceMotion||matchMedia('(prefers-reduced-motion: reduce)').matches;
   out.discrete=CSS.supports('overlay','auto')&&CSS.supports('transition-behavior','allow-discrete');
   out.untouchedAfterEdit=second===$('#results').children[1];
   if(S.version==='1.1.2'){
     check(out.untouchedAfterEdit && out.scrollDrift<2,'list continuity');
     check(!out.hitAfterClose && sheet.inert,'closed sheet interaction');
     if(out.discrete)check(out.drawsExit===!out.reduced,'exit motion preference');
     check(out.reusedCards===8 && out.reusedSettings===9,'repeated navigation');
   }
   const note=S.items[0],text='**加粗** 和 `代码` <示例>\n'.repeat(1600);
   note.detail=text;
   const start=performance.now();
   detail(note.id); void sheet.offsetHeight;
   out.longNoteMs=Math.round(performance.now()-start);
   const more=sheet.querySelector('.detail-tools details');
   out.initialPreviewNodes=more.querySelector('.detail').childElementCount;
   check(sheet.querySelector('[name=detail]').value===text,'editable original');
   more.open=true;
   for(let i=0;i<20&&!more.querySelector('.detail b');i++)await frame();
   check(more.querySelectorAll('.detail b').length===1600 && more.querySelector('.detail').textContent.includes('<示例>'),'preview content');
   if(S.version==='1.1.2')check(out.initialPreviewNodes===0,'deferred preview');
   closeSheet();await sleep(200);
   out.openNow=sheet.open;out.ok=true;
 } catch(e){out.error=String(e);}
 window.performanceProbe=out;
})();
