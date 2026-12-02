// HTML comparison and motion fixtures use ephemeral records supplied by the prototype.
// The transfer-page instrument exercises the real asynchronous SQLite path separately.
const nativeArchiveRequest=requestArchivePage;
requestArchivePage=(request,p)=>{
 const rows=S.items.filter(i=>(!p.category||i.category===p.category)&&(!p.kind||i.kind===p.kind)&&
   (!p.tag||(i.tags||[]).includes(p.tag))&&(!p.query||[i.title,i.detail,i.category,...(i.tags||[])].join(' ').toLowerCase().includes(p.query.toLowerCase())));
 archiveResult(request,JSON.stringify({items:rows.slice(p.offset,p.offset+40),more:rows.length>p.offset+40}));
};
window.restoreArchiveRequest=()=>{requestArchivePage=nativeArchiveRequest;archiveFilterKey='';};
