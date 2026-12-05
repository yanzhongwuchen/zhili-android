'use strict';

function setting(title,sub,action,id='',on=null,value='配置 ›',formatted=false){
 const switchOn=on!==null;
 const description=formatted?documentRenderer.renderInline(sub):esc(sub);
 const names={homeCourse:'book',navSchedule:'cal',habits:'flame',modelSchedule:'cal',text:'cpu',vision:'eye',md:'down',csv:'down',guide:'info',release:'note',course:'cal'};
 const symbols={scheduleTools:'tool',calendarItems:'cal',chatSchedule:'cal',reviewMode:'layers',persona:'user',reviewOptions:'clock',permission:'bell',exact:'clock',reviewPanel:'review',theme:'moon',widget:'phone',backupAll:'down',restoreAll:'up',export:'down',categories:'tag',updates:'down',manual:'edit',editCategory:'tag'};
 const tile=icon(names[id]||symbols[action]||'chr');
 const control=switchOn?`<span class="toggle ${on?'on':''}"></span>`:`<span class="settings-val">${esc(value)}</span>`;
 return `<button type="button" class="settings-item clickable bare" data-a="${action}" data-id="${esc(id)}" ${switchOn?`role="switch" aria-checked="${on}"`:''}><span class="setting-tile">${tile}</span><span class="setting-copy"><b>${esc(title)}</b><span class="settings-sub">${description}</span></span>${control}</button>`;
}
function settings(){
 const o=S.options;
 const group=(title,rows)=>`<div class="settings-group-title">${title}</div><div class="settings-card">${rows.join('')}</div>`;
 const warning=S.exact===false?`<div class="warn-banner">${icon('alert')}<div class="tx"><b>准时提醒未授权</b>事项提醒可能延迟</div>${btn('去授权','exact')}</div>`:'';
 const profile=warning+`<div class="quick-cards"><button class="q-card" data-a="profile" data-id="text">${icon('cpu')}<small>AI 模型</small><b>${esc(S.text.configured?S.text.model:'本机速记')}</b><i>${S.text.active?'已启用':S.text.configured?'模型已停用':'未接入模型'}</i></button><button class="q-card" data-a="reviewOptions">${icon('review')}<small>晚间复盘</small><b>${o.review?'每天 '+esc(o.reviewTime||'21:30'):'未开启'}</b><i>${o.quiet?'免打扰 '+esc(o.quietStart||'23:00')+'–'+esc(o.quietEnd||'07:30'):'设置复盘提醒'}</i></button></div>`;
 return profile+group('首页与日程',[
   setting('首页显示今日课程','在「今日看板」中展示当天课程卡片与周次','switch','homeCourse',!!o.homeCourse),
   setting('导航栏显示「日程」','在底部查看课程、日程和待办截止时间','switch','navSchedule',o.navSchedule!==false),
   '<div class="settings-item theme-row"><span class="setting-tile">'+icon('cal')+'</span><span class="setting-copy"><b>周行程的周末</b><span class="settings-sub">自适应时，周六或周日有安排就同时显示两天</span></span><div class="theme-options" role="group" aria-label="周末显示方式">'+[['show','显示'],['hide','隐藏'],['auto','自适应']].map(([value,label])=>'<button type="button" data-a="weekendDisplay" data-id="'+value+'" aria-pressed="'+((o.weekendDisplay||'show')===value)+'">'+label+'</button>').join('')+'</div></div>',
   setting('打开日程','查看本周或单日安排','nav','course',null,'打开 ›'),
   setting('课程工具','课程列表、导入、调停课和作息','scheduleTools','',null,'打开 ›'),
   setting('习惯打卡模块','在今日看板中显示每日习惯与连续天数','switch','habits',o.habits!==false),
   setting('添加至手机系统日历','选择一条日程，打开系统日历保存','calendarItems','',null,'选择 ›')
 ])+group('AI 模型',[
   setting('对话附上日程和课表','向本轮模型发送相关日期的课程、节次时间、日程和待办摘要','switch','modelSchedule',!!o.modelSchedule),
   setting('同时附上手机日历','将可见日历事件的标题和时间附在对话中','chatSchedule','',null,o.modelSchedule&&o.modelCalendar&&S.calendarGranted?'已开启 ›':'未开启 ›'),
   setting('文本对话与自动整理',S.text.configured?S.text.model+' · '+(S.text.active?'已启用':'已停用'):'选择服务商并配置文本模型','profile','text'),
   setting('图片与文档识别',S.vision.configured?S.vision.model+' · '+(S.vision.active?'已启用':'已停用'):'配置支持图片输入的模型','profile','vision'),
   setting('整理卡片触发方式','控制 AI 何时弹出半自动确认卡片','reviewMode','',null,o.reviewMode==='batch'?'批量整理 ›':'实时卡片 + 批量整理 ›')
 ])+group('人设与提醒',[
   setting('默认人设与提示词',(o.persona||'高效秘书')+' · 支持自定义语气','persona','',null,'编辑 ›'),
   setting('晚间 AI 轻量复盘','自动汇总今日未完成事项，询问顺延或拆解','reviewOptions','',null,o.review?(o.reviewTime||'21:30')+' ›':'未开启 ›'),
   setting('免打扰时段','免打扰期间跳过复盘通知','reviewOptions','',null,o.quiet?'已开启 ›':'未开启 ›'),
   setting('系统通知','到期时由 Android 投递事项提醒','permission','',null,S.notifications?'已允许 ›':'去开启 ›'),
   setting('准时提醒','查看系统精确闹钟权限','exact','',null,S.exact?'已允许 ›':'去授权 ›'),
   setting('现在复盘','查看待处理事项，安排明天','reviewPanel','',null,'查看 ›')
 ])+group('外观与桌面小组件',[
   '<div class="settings-item theme-row"><span class="setting-tile">'+icon('moon')+'</span><b>界面外观</b><div class="theme-options" role="group" aria-label="界面外观">'+[['light','浅色'],['dark','深色'],['system','系统']].map(([key,label])=>'<button data-a="setTheme" data-id="'+key+'" aria-pressed="'+((o.theme||'system')===key)+'">'+label+'</button>').join('')+'</div></div>',
   setting('桌面小组件','添加事项、习惯、快捷记录和课表组件','widget','',null,'选择 ›')
 ])+group('数据备份与导出',[
   setting('换机备份','将对话、归档、打卡和课表保存为本地 `.zip` 文件','backupAll','',null,'备份 ›',true),
   setting('恢复换机备份','选择本地备份，核对数量后替换设备数据','restoreAll'),
   setting('导出归档（Markdown）','生成 `.md` 文件，可在 Obsidian 或 Notion 阅读','export','md',null,'导出 ›',true),
   setting('导出归档（CSV 表格）','可用 Excel / Numbers 直接打开统计','export','csv',null,'导出 ›'),
   setting('自定义分类','新增、排序或修改分类颜色','categories','',null,'管理 ›')
 ])+group('关于与版本更新',[
   `<button type="button" class="settings-item bare about-row" data-a="about"><img src="brand.png" alt=""><span class="setting-copy"><b>关于智理 AI</b><span class="settings-sub">当前版本 v${esc(S.version)}（Build ${esc(S.build)}）</span></span><span class="settings-val">详情 ›</span></button>`,
   setting('设置说明','模型、提醒与数据迁移','settingsDoc','guide',null,'查看 ›'),
   setting('本版更新','查看已安装版本的更新公告','settingsDoc','release',null,'查看 ›'),
   setting('检查更新','查看正式版，选择 GitHub 或镜像源','updates','',null,'打开 ›')
 ]);
}
function updatePanel(readState=()=>api('updateState')){
 const initial=readState();
 const queryChoices={auto:'自动检测',github:'仅 GitHub'};
 for(const host of initial.apiMirrors)queryChoices[host==='gh-proxy.com'?'mirror':host]=host+' 优先';
 const downloadChoices={auto:'自动测速选源'};
 for(const host of initial.downloadSources)downloadChoices[host]=host==='GitHub'?'仅 GitHub':host+' 优先';
 modal('检查更新',field('版本查询源',select('query',queryChoices,initial.query))
   +field('安装包下载源',select('download',downloadChoices,initial.download))
   +'<p class="hint" role="status" id="updateMessage"></p><section id="releaseNotes" class="document-card" hidden><h3 class="document-label"></h3><div class="document-body"></div></section>',
   '<button type="button" class="secondary" id="checkUpdate">检查更新</button>'
   +'<button type="button" class="primary-btn" id="applyUpdate" hidden></button>');
 const form=$('#sheetForm'),message=$('#updateMessage'),notes=$('#releaseNotes');
 const check=$('#checkUpdate'),apply=$('#applyUpdate');
 let timer,phase,shownNotes;
 function render(){
   clearTimeout(timer);
   if(!sheet.open||!message.isConnected)return;
   const s=readState();phase=s.phase;
   const working=['checking','downloading','queued','permission'].includes(phase);
   form.elements.query.disabled=working;form.elements.download.disabled=working;
   check.disabled=working;apply.hidden=phase!=='available'&&phase!=='ready';
   apply.textContent=phase==='ready'?'继续安装':'立即更新';
   const text=s.message||('当前版本 '+S.version+'。点「检查更新」查询最新正式版。');
   if(message.textContent!==text)message.textContent=text;
   notes.querySelector('.document-label').textContent=s.version?'正式版 '+s.version+' 更新公告':'更新公告';
   if(shownNotes!==s.notes){
     shownNotes=s.notes;
     notes.querySelector('.document-body').innerHTML=markdownDocument(s.notes);
   }
   notes.hidden=!s.notes?.trim();
   syncSheetChoices();
   if(working)timer=setTimeout(render,500);
 }
 form.elements.query.onchange=form.elements.download.onchange=()=>{
   api('updateSources',{query:form.elements.query.value,download:form.elements.download.value});render();
 };
 check.onclick=()=>{api('checkUpdate');render();};
 apply.onclick=()=>{try{api(phase==='ready'?'installUpdate':'downloadUpdate');render();}catch(e){notify(e.message);}};
 render();
}
function viewAction(act,id){
 switch(act){
 case 'chatOptions':{
   const pending=S.drafts.filter(d=>d.session_id===S.session).length;
   const rows=setting('历史会话','','sessionHistory','',null,'›')+
     (S.session===S.currentSession?setting('一键整理','','batch','',null,pending?pending+' 项待确认 ›':'›'):'')+
     setting('文本模型',S.text.active?S.text.model:'本机速记','profile','text',null,'›')+
     setting('对话人设',S.options.persona||'高效秘书','persona','',null,'›');
   modal('对话操作','<div class="settings-card chat-action-list">'+rows+'</div>');
   break;
 }
 case 'chatMaterials':{
   const rows=[['粘贴聊天记录','paste'],['图片或课表截图','image'],['PDF 或文本文件','chooseFile'],['网页链接','attach']];
   modal('添加资料','<div class="settings-card chat-action-list">'+rows.map(([label,action])=>setting(label,'',action,'',null,'›')).join('')+'</div>');
   break;
 }
 case 'settingsDoc':settingsDocument(id);break;
 case 'updates':updatePanel();break;
 case 'setTheme':prefs({theme:id});break;
 case 'quickTheme':closeSheet();prefs({theme:lastTheme?'light':'dark'});break;
 case 'day':selectedWeekday=Number(id);renderCalendar();break;
 case 'weekendDisplay':prefs({weekendDisplay:id});break;
 case 'weekCluster':openWeekCluster(JSON.parse(id));break;
 case 'collision':modal('同节次课程',id.split(',').map(n=>{const i=byId(n);return setting(i.title,courseSlot(i),'detail',i.id,null,'查看 ›')}).join(''));break;
 case 'paste':
   modal('📋 粘贴外部 AI / 微信聊天记录',field('支持豆包 / DeepSeek / ChatGPT / 微信群通知',area('external','',2)),saveButton('✨ AI 智能解析并批量整理'),f=>{
     const pasted=f.get('external').trim();
     if(!pasted)throw Error('请先粘贴聊天记录');
     if($('#input').value.trim())throw Error('请先处理输入框中尚未发送的内容');
     $('#input').value=pasted;send(true);closeSheet();
   });break;
 case 'image':closeSheet();api('file',{kind:'image'});break;
 case 'filters':{
   const tags=Array.from(new Set(S.items.flatMap(i=>i.tags||[])));
   const options=values=>Object.fromEntries([['','全部'],...values.map(x=>[x,'#'+x])]);
   modal('筛选归档',field('内容类型',select('kind',{'':'全部',...kinds},type))+field('标签',select('tag',options(tags),tag)),btn('手动新建记录','manual','','secondary')+saveButton('应用筛选'),f=>{type=f.get('kind');tag=f.get('tag');closeSheet();draw()});break;
 }
 case 'aiSearch':aiSearch=!aiSearch;renderArchive();$('#search').focus();break;
 case 'backupAll':case 'restoreAll':api('transfer',{restore:act==='restoreAll'});break;
 case 'subcheck':{
   const [itemId,index]=id.split(',').map(Number),i=byId(itemId);
   mutate('edit',{item:{...i,checks:i.checks.map((c,n)=>n===index?{...c,done:!c.done}:c)}});break;
 }
 case 'calendarItems':{
   const events=S.items.filter(i=>i.kind==='event'&&moment(i));
   modal('添加到系统日历',events.length?events.map(i=>setting(i.title,timeLabel(i),'calendar',i.id,null,'添加 ›')).join(''):empty('暂无设定了日期的日程'));break;
 }
 case 'about':modal('关于智理 AI',`<div class="about-brand"><img src="brand.png" alt=""><strong>智理 v${esc(S.version)}</strong></div>${markdownDocument('对话与归档保存在**此设备**。启用模型后，近期对话、相关记录和选定附件会发送给所配置的服务商。')}`,btn('完成','close','','primary-btn'));break;
 case 'widget':widgetCatalog();break;
 case 'widgetPreview':widgetGallery();break;
 case 'pinWidget':notify(api('pinWidget',{provider:id}));break;
 case 'widgetSize':widgetSize=id;widgetVariant=0;widgetGallery();break;
 case 'widgetToggle':mutate('toggle',{id:Number(id)});widgetGallery();break;
 case 'widgetCheck':viewAction('subcheck',id);widgetGallery();break;
 case 'widgetSkin':widgetSkin=id;widgetGallery();break;
 case 'widgetVariant':widgetVariant=Number(id);widgetGallery();break;
 case 'toggleDetail':mutate('toggle',{id:Number(id)});detail(id);break;
 case 'manual':closeSheet();editor({kind:'task',category:cat||'生活',title:'',detail:''});break;
 default:return false;
 }
 return true;
}
function widgetCatalog(){
 const widgets=api('widgetList');
 const rows=widgets.map(w=>setting(w.name,w.description,'pinWidget',w.provider,null,'添加 ›')).join('');
 modal('桌面小组件',rows+'<p class="hint">也可以长按桌面空白处，在系统小组件列表中选择智理。</p>',
   btn('查看样式预览','widgetPreview','','secondary')+btn('完成','close','','primary-btn'));
}
let widgetSize='medium',widgetSkin='light',widgetVariant=0;
function widgetGallery(){
 const sizes={lock:'锁屏组件',small:'小号 2×2',medium:'中号 4×2',large:'大号 4×4'};
 const skins={light:'☀️ 极简浅色',dark:'🌙 深邃暗夜',glass:'🫧 磨砂透明',morandi:'🎨 柔和莫兰迪'};
 const variants={lock:['锁屏胶囊 + 进度环'],small:['倒计时 + 习惯','快捷 AI + 完成率'],medium:['双栏日程待办','纯待办清单','习惯周热力条'],large:['全能今日看板','灵感 & 清单便签墙']};
 const choices=(entries,current,act,prefix='')=>`<div class="w-pill-tabs">${Object.entries(entries).map(([k,t])=>btn(prefix+t,act,k,'w-tab'+(String(current)===k?' active':''))).join('')}</div>`;
 const tasks=S.items.filter(i=>['task','event'].includes(i.kind)&&belongs(i,day()));
 const habits=S.items.filter(i=>i.kind==='habit'&&!i.done&&(i.frequency!=='weekdays'||![0,6].includes(day().getDay())));
 const next=S.items.filter(i=>!i.done&&i.due>=Date.now()).sort((a,b)=>a.due-b.due)[0];
 const nextTitle=esc(next?.title||'暂无安排'),nextMeta=esc(next?[stamp(next.due),next.location||next.category].join(' · '):'');
 const pct=tasks.length?Math.round(100*tasks.filter(i=>i.done).length/tasks.length):0;
 const progress=habits.filter(habitDone).length+'/'+habits.length;
 const shortDate=day().toLocaleDateString('zh-CN',{month:'long',day:'numeric',weekday:'short'});
 const taskLines=(items,showTime=false)=>items.map(i=>`<button class="w-todo-line bare ${i.done?'finished':''}" data-a="widgetToggle" data-id="${i.id}"><span>${i.done?'☑️':'⬜'}</span><span class="w-line-title">${esc(i.title)}</span>${showTime?`<small class="w-muted">${esc(timeLabel(i))}</small>`:''}</button>`).join('')||'<div class="w-muted">今天暂无待办</div>';
 const card=(inner,cls='')=>`<div class="w-card skin-${widgetSkin} ${cls}">${inner}</div>`;
 const title=(l,r='')=>`<div class="w-heading"><b>${l}</b><span class="w-muted">${r}</span></div>`;
 const nextBlock=`<strong class="w-subtitle">${nextTitle}</strong><div class="w-muted">${nextMeta}</div>`;
 let body;
 if(widgetSize==='lock'){
    body=`<div class="lock-clock"><div>${shortDate}</div>${clock(new Date())}</div><div class="w-lock-row"><div class="w-lock-pill">${title('⏰ 即将到来')}<strong>${nextTitle}</strong><div class="w-muted">${nextMeta}</div></div><div class="w-lock-circle"><strong>${progress}</strong><small>习惯</small></div></div>`;
 }else if(widgetSize==='small'){
   const one=widgetVariant?`${btn('💬','chat','','bare widget-quick')}<div><b>快捷跟 AI 说</b><div class="w-muted">记待办 / 存灵感 / 识图</div></div>`:`<div>${title('⏰ 下一项安排')}${nextBlock}</div>`;
   const two=widgetVariant?`${title('✅ 今日进度',pct+'%')}<strong class="w-progress">${tasks.filter(i=>i.done).length}/${tasks.length}</strong><progress max="100" value="${pct}"></progress>`:
   `${title('习惯打卡',progress)}<div>${habits.slice(0,3).map(i=>btn((habitDone(i)?'✅ ':'⭕ ')+i.title,'widgetToggle',i.id,'bare w-todo-line')).join('')}</div>`;
   body=`<div class="w-small-grid">${card(one,'w-square')}${card(two,'w-square')}</div>`;
 }else if(widgetSize==='medium'){
   if(widgetVariant===0){
     body=card(`<div class="w-next"><div>${title(shortDate)}${nextBlock}</div><small>${S.notifications?'⏰ 系统提醒已开启':'系统通知未开启'}</small></div><div>${title('今日待办（可直接勾选）')}${taskLines(tasks.slice(0,3))}</div>`,'w-two-columns');
   }else if(widgetVariant===1){
     body=card(title('✅ 今日待办清单',`${tasks.filter(i=>i.done).length}/${tasks.length} 已完成`)+taskLines(tasks.slice(0,4),true));
   }else{
     const heat=weekdays.map((d,n)=>{const key=ymd(day(n-(day().getDay()+6)%7)),nDone=habits.filter(i=>(i.logs||[]).includes(key)).length;
       return `<div class="heat-cell ${nDone?'logged':''}" aria-label="${d} ${nDone} 次打卡">${d.slice(-1)}</div>`}).join('');
     body=card(title('🔥 本周习惯打卡热力','最长连续 '+Math.max(0,...habits.map(streak))+' 天')+`<div class="w-muted">今日已完成 ${progress} 项习惯</div><div class="heat-bar">${heat}</div>`);
   }
 }else if(!widgetVariant){
   const board=(S.options.homeCourse||S.options.navSchedule!==false)?readOverview(day(),1):null;
   const courses=S.options.homeCourse||S.options.navSchedule!==false?(board?(board.rows||[]):S.items.filter(i=>courseOn(i,day()))).slice(0,2):[];
   const focus=courses.length?`<div class="w-small-grid">${courses.map(i=>`<div class="w-inset"><small>${esc(i.clock||courseSlot(i))} · ${esc(i.location||'')}</small><b>${esc(i.title)}</b></div>`).join('')}</div>`:`<div class="w-inset">${title('今日专注重点')}${nextBlock}</div>`;
   body=card(title('☀️ 今日总览 · '+shortDate)+focus+title('✅ 今日待办')+taskLines(tasks.slice(0,3))+`<div class="w-heading"><b>习惯 ${progress}</b>${btn('💬 快捷跟 AI 说','chat','','w-tab')}</div>`);
 }else{
   const idea=S.items.find(i=>i.kind==='idea'),check=S.items.find(i=>i.kind==='checklist');
   body=card(title('📌 置顶清单 & 最近灵感')+`<div class="w-inset"><b>💡 ${esc(idea?.title||'最近灵感')}</b><div class="w-muted">${esc(idea?.detail||'暂无灵感')}</div></div>`+title('🛒 '+esc(check?.title||'清单'))+(check?.checks||[]).slice(0,3).map((c,n)=>btn((c.done?'☑️ ':'⬜ ')+c.text,'widgetCheck',check.id+','+n,'bare w-todo-line')).join(''));
 }
 const wallpaper=widgetSize==='lock'?'glass-bg':{dark:'dark-bg',morandi:'morandi-bg',glass:'glass-bg',light:''}[widgetSkin];
 modal('桌面小组件样式库',choices(sizes,widgetSize,'widgetSize')+(variants[widgetSize].length>1?choices(variants[widgetSize],widgetVariant,'widgetVariant','样式：'):'')+(widgetSize==='lock'?'':choices(skins,widgetSkin,'widgetSkin'))+`<div class="widget-wallpaper ${wallpaper}">${body}</div><p class="widget-note">此处为样式预览。点下方按钮可查看本机支持添加的桌面组件。</p>`,btn('选择桌面组件','widget','','primary-btn'));
}
$('#search').addEventListener('keydown',e=>{
 if(e.key==='Enter'&&!e.isComposing&&aiSearch&&terms.trim()){
   e.preventDefault();
   if(!S.text.active){notify('请先在设置中启用文本模型');return}
   if(S.busy){notify("上一条请求仍在处理中");return;}
   if(S.file){notify("请先在对话中处理已选择的附件");return;}
   try{
     currentChat();api("send",{body:"请根据已归档的记录回答，不创建整理卡："+terms.trim()});
     refresh();
     searchTurn=S.messages.filter(m=>m.role==="user").at(-1)?.id||0;
     renderArchive();
   }catch(error){notify(error.message)}

 }
});

function scheduleTools(){
 const sections=[
   ['课程', [['courses','课程列表'],['main','按节次排课'],['schedules','管理多份课表'],['import','导入课程']]],
   ['学期安排', [['semester','学期设置'],['routines','节次作息'],['days','调课与停课'],['holidays','节假日']]],
   ['更多', [['notifications','课前提醒'],['notes','课程备注'],['appearance','排课视图设置'],['backup','备份与分享'],['about','帮助与许可']]]
 ];
 modal('课程工具',sections.map(([heading,rows])=>'<div class="settings-group-title">'+heading+'</div><div class="settings-card">'+
   rows.map(([route,name])=>setting(name,'','fullCourse',route,null,'›')).join('')+'</div>').join(''));
}
