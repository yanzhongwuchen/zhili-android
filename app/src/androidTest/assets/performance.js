// Exercise the installed WebView with synthetic data. All changes stay in page memory.
(async () => {
 const frame = () => new Promise(requestAnimationFrame);
 const settled = async()=>{while(archiveTimer||loadingPage)await frame();await frame();};
 const require = (ok, label) => { if (!ok) throw Error(label); };
 const out = { archiveMs: [], searchMs: [] };
 try {
   S.items = Array.from({length: 1500}, (_, index) => ({
     id: index + 1, title: '记录 ' + index, kind: 'note', category: '分类' + index % 4,
     detail: '合成归档正文 ' + index, tags: ['标签' + index % 3]
   }));
   S.messages = Array.from({length: 120}, (_, i) => ({id: i+1, body: '对话 '+i, role: i%2?'assistant':'user', state: 'ok'}));
   S.links = []; S.attachments = []; S.drafts = [];
   const realApi = api;
   let calls = 0;
   api = (op, payload) => {
     if (op !== 'courseOverview') return realApi(op,payload);
     calls++;
     return {ready:true, id:1, rows:[], sections:Array(12).fill('08:00')};
   };
   S.options.navSchedule = true;
   for (let i=0; i<6; i++) {
     nav('settings'); terms=''; await frame();
     let start=performance.now(); nav('archive'); void $('#results').offsetHeight;
     if(i) out.archiveMs.push(Math.round(performance.now()-start));
     out.initialCards=$('#results').querySelectorAll('.archive-card').length;
     start=performance.now();
     const search=$('#search'); search.value='归档正文 14'; search.dispatchEvent(new Event('input',{bubbles:true}));
     await settled(); void $('#results').offsetHeight;
     if(i) out.searchMs.push(Math.round(performance.now()-start));
     require($('#results').textContent.includes('记录 14'),'search results');
   }
   const search=$('#search');
   search.value='归档正文 1499'; search.dispatchEvent(new Event('input',{bubbles:true})); await settled();
   require($('#results').querySelectorAll('.archive-card').length===1 && $('#results').textContent.includes('记录 1499'),'last record search');
   search.value=''; search.dispatchEvent(new Event('input',{bubbles:true})); await settled();
   let more=$('#archiveMore');
   if(more) {
     const archive=$('#view-archive');
     archive.scrollTop=archive.scrollHeight;
     for(let i=0;i<20 && $('#results').childElementCount===out.initialCards;i++)await frame();
     require($('#results').childElementCount>out.initialCards,'automatic next page');
     archive.scrollTop=0;
     while(!more.hidden) action('moreArchive');
     require($('#results').querySelectorAll('.archive-card').length===S.items.length,'all pages available');
   }
   const navBefore=$('#bottomNav [data-id=chat]');
   nav('chat'); out.navRetained=navBefore===$('#bottomNav [data-id=chat]');
   const prior=$('#msg-119'); S.messages[119].body='更新后的对话'; renderChat();
   require($('#msg-120').textContent.includes('更新后的对话'),'message update');
   out.chatRetained=prior===$('#msg-119');
   main.scrollTop=65;
   const anchor=$('#msg-71'), anchorTop=anchor.getBoundingClientRect().top;
   action('earlier');
   out.earlierDrift=Math.round(Math.abs(anchor.getBoundingClientRect().top-anchorTop));
   require(!!$('#msg-21'),'earlier messages');
   nav('course'); action('mode','day'); action('day','1'); action('day','2');
   out.courseReads=calls;
   require(!$('#calTimelinePane').hidden && $('.day-pill.active').dataset.id==='2','selected day');
   action('mode','week'); action('shift','1'); out.afterWeekShift=calls;
   require(!$('#calTimetablePane').hidden,'week mode');
   nav('archive'); action('detail','1500'); require(sheet.open,'detail sheet'); goBack(); require(!sheet.open,'back');
   out.reduced=matchMedia('(prefers-reduced-motion: reduce)').matches;
   out.systemMotion=document.documentElement.dataset.motion||'';
   out.pageAnimation=getComputedStyle($('#view-archive > .page-header')).animationName;
   if (out.systemMotion) {
     require(out.earlierDrift<=1,'reading position');
     const reduced=out.systemMotion==='reduce'||out.reduced;
     require(out.pageAnimation===(reduced?'none':'page-arrival'),'motion preference');
     if(!reduced){
       nav('chat'); nav('settings'); nav('archive');
       const page=$('#view-archive > .page-header');
       const motion=page.getAnimations().find(a=>a.animationName==='page-arrival');
       require(!!motion,'rapid tab motion');
       motion.pause(); motion.currentTime=65;
       out.halfwayX=new DOMMatrix(getComputedStyle(page).transform).m41;
       motion.finish();
       require(Math.abs(out.halfwayX)>0 && Math.abs(out.halfwayX)<8 && getComputedStyle(page).transform==='none','motion settles');
     }
     action('detail','1500');const start=sheet.getAnimations()[0];
     action('detail','1499');
     require(sheet.open && sheet.querySelector('[name="title"]').value==='记录 1498' && sheet.getAnimations()[0]===start,'sheet continuity');
     goBack();
   }
   out.ok=true;
 } catch (e) {out.error=String(e);}
 window.performanceProbe=out;
})();
