/* Settings documentation and release notes share a local Markdown renderer. */
'use strict';
const documentRenderer = window.markdownit({html:false, linkify:false, typographer:false});
function webLink(raw){
  try {
    const url=new URL(raw);
    return ['https:','http:'].includes(url.protocol) && !url.username && !url.password ? url.href : '';
  } catch { return ''; }
}
documentRenderer.validateLink = raw => Boolean(webLink(raw));
documentRenderer.renderer.rules.image = (tokens,index,options,env,renderer) =>
  documentRenderer.utils.escapeHtml(renderer.renderInlineAsText(tokens[index].children||[],options,env));
documentRenderer.renderer.rules.table_open = () => '<div class="md-table" role="region" aria-label="表格" tabindex="0"><table>';
documentRenderer.renderer.rules.table_close = () => '</table></div>';
documentRenderer.core.ruler.after('inline','task-markers',state=>{
  state.tokens.forEach((token,i)=>{
    if(token.type!=='inline' || state.tokens[i-1]?.type!=='paragraph_open' || state.tokens[i-2]?.type!=='list_item_open')return;
    const first=token.children?.[0];
    if(first?.type==='text')first.content=first.content.replace(/^\[([ xX])\]\s+/,(_,mark)=>mark===' '?'☐ ':'☑ ');
  });
});
function markdownDocument(source){
  return '<article class="journal-md">'+documentRenderer.render(String(source||''))+'</article>';
}
document.addEventListener('click',event=>{
  const link=event.target.closest('.journal-md a[href]');
  if(!link)return;
  event.preventDefault();
  const url=webLink(link.getAttribute('href'));
  if(url)try{api('openDocumentLink',{url});}catch(error){notify(error.message);}
});
function settingsDocument(id){
  const title=id==='release'?'本版更新 · '+S.version:'设置说明';
  modal(title,markdownDocument(api('settingsDocument',{id})),btn('完成','close','','primary-btn'));
}
