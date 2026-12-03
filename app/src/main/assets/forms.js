'use strict';
const field=(title,control)=>`<label class="form-group"><span class="form-label">${esc(title)}</span>${control}</label>`;
const input=(name,value='',type='text',attr='')=>`<input class="form-input" type="${type}" name="${name}" value="${esc(value)}" ${attr}>`;
const select=(name,values,chosen)=>`<select class="form-select" name="${name}">${Object.entries(values).map(([v,t])=>`<option value="${esc(v)}" ${String(chosen)===v?'selected':''}>${esc(t)}</option>`).join('')}</select>`;
const area=(name,value,lines=3)=>`<textarea class="form-textarea" name="${name}" rows="${lines}">${esc(value)}</textarea>`;
const saveButton=t=>`<button type="submit" class="primary-btn">${esc(t)}</button>`;
const checkline=(name,label,checked)=>`<label class="selectline"><input name="${name}" type="checkbox" ${checked?'checked':''}>${esc(label)}</label>`;
const group=(a,b)=>`<div class="grid2">${a}${b}</div>`;
function extras(i,kind){
 const at=field('开始时间',input('startAt',i.startAt||'', 'datetime-local','step="any"'));
 const end=field('结束时间',input('endAt',i.endAt||'','datetime-local','step="any"'));
 const clock=field('每日提醒时刻',input('clock',i.clock||'','time'));
 if(kind==='course')return group(field('星期',select('weekday',{'1':'周一','2':'周二','3':'周三','4':'周四','5':'周五','6':'周六','7':'周日'},i.weekday||1)),field('周次规则',select('parity',{all:'每周',odd:'单周',even:'双周'},i.parity||'all')))+group(field('开始节次',input('period',i.period||1,'number','min="1" max="24" required')),field('结束节次',input('periodEnd',i.periodEnd||i.period||1,'number','min="1" max="24" required')))+group(field('起始周',input('firstWeek',i.firstWeek||1,'number','min="1" max="53" required')),field('结束周',input('lastWeek',i.lastWeek||16,'number','min="1" max="53" required')))+group(field('上课时刻',input('clock',i.clock||'','time')),field('提前提醒（分钟）',input('advance',i.advance||0,'number','min="0" max="1440"')))+field('任课教师',input('teacher',i.teacher||''));
 if(kind==='habit')return field('频率',select('frequency',{daily:'每天',weekdays:'工作日'},i.frequency||'daily'))+clock;
 const reminder=field('系统提醒时间',input('due',i.due?local(i.due):'','datetime-local'));
 const date=input('planDate',i.startAt||i.endAt?'':i.planDate||'','date');
 const deadline=(i.startAt&&i.endAt?at:'')+field('截止时间',input('endAt',i.endAt||i.startAt||'','datetime-local','step="any"'))+field('仅指定截止日期',date);
 if(kind==='task')return deadline+field('优先级',select('priority',{普通:'普通',高:'高',低:'低'},i.priority||'普通'))+reminder;
 if(kind==='event')return at+end+field('仅指定日期',date)+reminder;
 if(kind==='checklist')return field('清单子项（每行一项）',area('checks',(i.checks||[]).map(c=>c.text).join('\n'),4))+deadline+reminder;
 return reminder;
}
function editor(i,draft=0){
 const form=field('标题',input('title',i.title,'text','required maxlength="240"'))+group(field('类型',select('kind',kinds,i.kind)),field('分类',input('category',i.category||'生活','text','list="categories" required maxlength="32"')))+`<datalist id="categories">${categories().map(c=>`<option value="${esc(c)}"></option>`).join('')}</datalist>`+
 field('正文 / Markdown',area('detail',i.detail||''))+field('标签（空格或逗号分隔）',input('tags',(i.tags||[]).map(t=>'#'+t).join(' ')))+field('地点',input('location',i.location||''))+`<div id="extras">${extras(i,i.kind)}</div>`;
 modal(draft?'微调整理卡':i.id?'编辑记录':'新建记录',form,saveButton(draft?'保存微调':'保存记录'),f=>{
 const item={...i};for(const k of ['title','kind','category','detail','location'])item[k]=f.get(k).trim();
 item.tags=[...new Set(f.get('tags').split(/[\s,，#]+/).filter(Boolean))];
 for(const k of ['startAt','endAt','planDate','priority','frequency','teacher','parity','clock']){if(f.has(k))item[k]=f.get(k);else delete item[k]}
 for(const k of ['weekday','period','periodEnd','firstWeek','lastWeek','advance']){if(f.has(k))item[k]=Number(f.get(k));else delete item[k]}
 if(item.startAt&&item.endAt&&Date.parse(item.startAt)>Date.parse(item.endAt))throw Error('结束时间须晚于开始时间');
 if(item.endAt||item.startAt)delete item.planDate;
 if(item.periodEnd<item.period||item.lastWeek<item.firstWeek)throw Error('结束节次或结束周不能早于起始值');
 item.due=f.get('due')?(i.due&&local(i.due)===f.get('due')?i.due:Date.parse(f.get('due'))):0;
 if(f.has('checks'))item.checks=f.get('checks').split('\n').map(s=>s.trim()).filter(Boolean).map(t=>({text:t,done:(i.checks||[]).some(c=>c.text===t&&c.done)}));
 mutate('edit',{item,draft},draft?'已更新待确认卡片':'已保存');closeSheet();
 });
 sheet.querySelector('[name=kind]').addEventListener('change',e=>$('#extras').innerHTML=extras(i,e.target.value));
 $('#extras').addEventListener('input',({target})=>{
   if(!target.value)return;
   const controls=target.form.elements;
   if(target.name==='planDate'){
     if(controls.startAt)controls.startAt.value='';
     if(controls.endAt)controls.endAt.value='';
   }else if((target.name==='startAt'||target.name==='endAt')&&controls.planDate){
     controls.planDate.value='';
   }
 });
}
function md(s){
 return String(s||'').split(/```/).map((part,n)=>n%2?`<pre><code>${esc(part.trim())}</code></pre>`:esc(part).replace(/^#{1,4} (.+)$/gm,'<strong>$1</strong>').replace(/\*\*([^*\n]+)\*\*/g,'<b>$1</b>').replace(/`([^`\n]+)`/g,'<code>$1</code>').replace(/^[-*] /gm,'• ')).join('');
}
function detail(id){
 const record=byId(id);if(!record)throw Error("找不到这条记录");
 if(record.kind==="course"){courseDetail(record);return}
 const extra=(["task","event","checklist","habit"].includes(record.kind)?btn(record.kind==="habit"?"切换今日打卡":record.done?"标为未完成":"标为已完成","toggleDetail",record.id,"secondary"):"")+btn("更多字段","edit",record.id,"secondary")+btn("删除记录","delete",record.id,"danger");
 const opts=Object.fromEntries(categories().map(c=>[c,c]));
 const form=field("标题",input("title",record.title,"text",'required maxlength="240"'))+field("分类",select("category",opts,record.category))+field("Markdown 正文 / 备注",area("detail",record.detail||""));
 const checks=(record.checks||[]).map((c,n)=>checkline("check-"+n,c.text,c.done)).join("");
 const original=record.source&&(S.messages.find(m=>m.id===record.source)||api('messageSource',{id:record.source}));
 const sourceName=original?'来自 AI 对话 · '+stamp(original.at):'手动创建';
 const footer=(record.source?btn("💬 查看原对话","source",record.source,"source-pill"):"");
 const timing=itemTimes(record).map(([label,value])=>`<div class="form-group"><span class="form-label">${esc(label)}</span>${esc(value)}</div>`).join('');
 modal("编辑记录（支持 Markdown）",form+checks+timing+`<div class="detail-tools"><span>来源锚点：${esc(sourceName)}</span><details><summary>更多操作</summary>${extra}${record.kind==="event"&&moment(record)?btn("添加到系统日历","calendar",record.id) :""}<div class="detail"></div></details></div>`,saveButton("保存修改"),f=>{
 const item={...record,title:f.get("title").trim(),category:f.get("category"),detail:f.get("detail")};
 if(record.checks)item.checks=record.checks.map((c,n)=>({...c,done:f.has("check-"+n)}));
 mutate("edit",{item},"已保存修改");closeSheet();
 });
 const more=sheet.querySelector('.detail-tools details');
 more.addEventListener('toggle',function renderPreview(){
   if(!more.open)return;
   more.querySelector('.detail').innerHTML=md(record.detail);
   more.removeEventListener('toggle',renderPreview);
 });
 if(footer)$("#sheetTitle").insertAdjacentHTML("beforeend",footer);
}
function courseDetail(i){
 const place=[i.location,i.teacher].filter(Boolean).map(esc).join(" · ");
 const plan=weekdays[(i.weekday||1)-1]+" · "+courseSlot(i)+" · "+(i.firstWeek||1)+"–"+(i.lastWeek||16)+" 周";
 const lines=esc(plan)+" · "+({odd:"单周",even:"双周",all:"每周"}[i.parity||"all"]);
 const body=box('<b>'+esc(i.title)+'</b><div class="hint">'+lines+'</div>'+place)+
   (i.clock?'<p class="hint">上课 '+esc(i.clock)+'</p>':'')+
   (i.due?'<p class="hint">下次提醒 '+esc(stamp(i.due))+'</p>':'')+
   '<div class="detail">'+md(i.detail)+'</div>'+sourcePill(i);
 modal("📚 课程详情",body+(S.nativeTimetable?btn("查看课程与调课","archiveCourse",i.id,"secondary"):""),btn("删除","delete",i.id,"danger")+btn("编辑课程","edit",i.id,"primary-btn"));
}
function chatSchedule(){
 const options=S.options;
 const controls='<div class="form-group"><div class="selectline"><input type="checkbox" name="schedule" id="shareSchedule"><label for="shareSchedule">对话附上日程和课表</label></div><p class="hint">向当前模型发送所问日期的课程、节次、日程和待办。</p></div>'
   +'<div class="form-group"><div class="selectline"><input type="checkbox" name="calendar" id="shareCalendar"><label for="shareCalendar">同时附上手机日历</label></div><p class="hint">允许读取系统日历后，只附上可见事件的标题和时间。</p></div>';
 modal('对话使用的日程',controls,btn('取消','close','','secondary')+saveButton('保存'),f=>{
   const schedule=f.has('schedule'),calendar=schedule && f.has('calendar');
   api('calendarSharing',{schedule,calendar});closeSheet();refresh();
   if(!calendar || S.calendarGranted)notify('日程共享设置已保存');
 });
 const schedule=$('#shareSchedule'),calendar=$('#shareCalendar');
 schedule.checked=!!options.modelSchedule;
 calendar.checked=schedule.checked && !!options.modelCalendar && !!S.calendarGranted;
 calendar.disabled=!schedule.checked;
 schedule.addEventListener('change',()=>{calendar.disabled=!schedule.checked;});
}
function prefs(changes,msg){mutate('options',{options:{...S.options,...changes}},msg)}
const providerBases={
 deepseek:{label:'DeepSeek',base:'https://api.deepseek.com'},
 aliyun:{label:'阿里云百炼（北京）',base:'https://dashscope.aliyuncs.com/compatible-mode/v1'},
 openai:{label:'OpenAI',base:'https://api.openai.com/v1'},
 custom:{label:'自定义兼容接口',base:''}
};
let profileRequest=0;
function profileResult(id,result){
 const status=$('#profileStatus');
 if(status)status.dispatchEvent(new CustomEvent('profile-result',{detail:{id,result}}));
}
function profile(role){
 const saved=S[role], vision=role==='vision';
 const normalize=base=>base.trim().replace(/\/+$/,'').replace(/\/chat\/completions$/,'');
 const savedBase=normalize(saved.base);
 const known=Object.keys(providerBases).find(key=>providerBases[key].base===savedBase)
     ||(savedBase==='https://api.deepseek.com/v1'?'deepseek':'custom');
 const initial=saved.configured?known:(vision?'aliyun':'deepseek');
 const baseFor=key=>saved.configured&&key===known?saved.base:providerBases[key].base;
 const options=Object.fromEntries(Object.entries(providerBases).map(([key,p])=>[key,p.label]));
 const body=field('服务商',select('provider',options,initial))
   +field('API 地址',input('base',baseFor(initial),'url','required autocomplete="off" placeholder="https://…/v1"'))
   +field('API Key',input('key','','password','autocomplete="off" autocapitalize="none" spellcheck="false"'))
   +(saved.hasKey?checkline('clearKey','清除已保存的密钥',false):'')
   +'<button type="button" class="secondary" id="fetchModels">获取可用模型</button>'
   +'<label class="form-group" id="modelChoices" hidden><span class="form-label">服务商返回的模型</span><select class="form-select"></select></label>'
   +field('模型 ID',input('model',saved.configured?saved.model:'','text','required spellcheck="false" placeholder="从列表选择，或手动输入"'))
   +checkline('active',vision?'启用视觉识图':'启用文本对话与整理',saved.configured?saved.active:true)
   +'<p class="hint">'+(vision?'请选择支持图片输入的模型。测试会向此地址发送应用生成的蓝色图片。':'测试会向此地址发送一条简短消息。')+'费用按服务商规则计算。</p>'
   +'<p id="profileStatus" class="hint" role="status" aria-live="polite"></p>';
 const values=f=>({role,base:f.get('base')||'',model:f.get('model')||'',key:f.get('key')||'',active:f.has('active'),clearKey:f.has('clearKey')});
 modal(vision?'接入视觉模型':'接入文本模型',body,'<button id="testProfile" type="button" class="secondary">测试连接</button>'+saveButton('保存配置'),f=>{
   mutate('profile',values(f),'模型配置已保存');closeSheet();
 });
 const form=$('#sheetForm'),{provider,base,model,key,clearKey}=form.elements;
 const status=$('#profileStatus'),choices=$('#modelChoices'),list=choices.querySelector('select');
 const fetch=$('#fetchModels'),test=$('#testProfile');
 let pending=0;
 function invalidate(dropList){
   pending=0;fetch.disabled=false;test.disabled=false;status.textContent='';
   if(dropList){list.replaceChildren();choices.hidden=true;}
 }
 function syncKey(){
   const same=saved.hasKey&&normalize(base.value)===savedBase;
   if(clearKey){
     clearKey.closest('label').hidden=!same;
     if(!same)clearKey.checked=false;
   }
   key.disabled=!!clearKey?.checked;
   key.placeholder=same?'已加密保存，留空沿用':'填写密钥，无鉴权的本机服务可留空';
 }
 base.readOnly=initial!=='custom';syncKey();
 provider.onchange=()=>{
   invalidate(true);key.value='';if(clearKey)clearKey.checked=false;
   base.value=baseFor(provider.value);base.readOnly=provider.value!=='custom';
   model.value=saved.configured&&provider.value===known?saved.model:'';
   syncKey();
 };
 base.oninput=()=>{invalidate(true);key.value='';model.value='';syncKey();};
 key.oninput=()=>invalidate(true);
 if(clearKey)clearKey.onchange=()=>{invalidate(true);key.value='';syncKey();};
 model.oninput=()=>{invalidate(false);list.value=model.value;syncSheetChoices();};
 list.onchange=()=>{if(list.value){model.value=list.value;invalidate(false);}};
 function check(op){
   const args=values(new FormData(form));
   if(!base.reportValidity() || (op==='testProfile'&&!model.reportValidity()))return;
   pending=++profileRequest;fetch.disabled=true;test.disabled=true;
   status.textContent=op==='listModels'?'正在读取模型列表…':'正在等待模型回复…';
   try{api(op,{...args,requestId:pending});}
   catch(e){invalidate(false);status.textContent=e.message;}
 }
 fetch.onclick=()=>check('listModels');test.onclick=()=>check('testProfile');
 status.addEventListener('profile-result',e=>{
   const {id,result}=e.detail;
   if(id!==pending||!sheet.open)return;
   invalidate(false);
   if(result.error){status.textContent=result.error;return;}
   if(result.models){
     const options=document.createDocumentFragment();
     options.append(new Option('请选择模型',''));
     for(const name of result.models)options.append(new Option(name,name));
     list.replaceChildren(options);
     choices.hidden=false;
     if(!model.value&&result.models.length===1)model.value=result.models[0];
     list.value=result.models.includes(model.value)?model.value:'';
     syncSheetChoices();
     status.textContent='已读取 '+result.models.length+' 个模型。';
   }else status.textContent=result.message;
 });
}
function exportDialog(defaultFormat){
 modal('导出归档',field('分类',select('category',Object.fromEntries([['','全部分类'],...categories().map(c=>[c,c])]),cat))+field('格式',select('format',{md:'Markdown',csv:'CSV'},defaultFormat||'md')),saveButton('选择保存位置'),f=>{
 const format=f.get('format'),category=f.get('category'),items=S.items.filter(i=>!category||i.category===category);
 if(!items.length)throw Error('所选分类暂无记录');
 const checks=i=>(i.checks||[]).map(c=>`- [${c.done?'x':' '}] ${c.text}`).join('\n');
 const cell=v=>{let s=String(v??'');if(/^[=+\-@\t\r]/.test(s))s="'"+s;return '"'+s.replaceAll('"','""')+'"'};
 const sources=format==='md'?new Map(api('exportSources',{category}).map(m=>[m.id,m.body])):null;
 const text=format==='md'?'# 智理归档\n\n'+items.map(i=>`## ${i.title}\n\n${kinds[i.kind]} · ${i.category} · ${i.done?'已完成':'已记录'}\n\n${(i.tags||[]).map(t=>'#'+t).join(' ')}\n\n${i.detail}\n${checks(i)}${i.due?'\n提醒 '+local(i.due):''}${i.source?'\n\n原话：'+(sources.get(i.source)||''):''}`).join('\n\n'):'\uFEFF'+[['标题','类型','分类','正文','提醒','完成','标签','清单','来源消息'],...items.map(i=>[i.title,kinds[i.kind],i.category,i.detail,i.due?local(i.due):'',i.done?'是':'否',(i.tags||[]).join(' '),checks(i),i.source||''])].map(r=>r.map(cell).join(',')).join('\r\n');
 api('export',{format,text});closeSheet();
 });
}
function reviewPanel(){
 const ids=new Set(api('reviewIds'));
 const items=S.items.filter(i=>ids.has(i.id));
 modal('晚间复盘',items.length?items.map(i=>`<div class="card pad"><strong>${esc(i.title)}</strong><div class="actions">${btn('顺延到明天','defer',i.id)}${btn('拆成小步骤','breakdown',i.id)}${btn('查看','detail',i.id)}</div></div>`).join(''):empty('当日事项已处理完毕'),btn('关闭','close','','secondary'));
}
function formAction(a,id){
 switch(a){
 case 'edit':editor(byId(id));break;
 case 'delete':{const i=byId(id);modal('删除记录',`<p>删除「${esc(i.title)}」并取消它的提醒？</p>`,btn('取消','close','','secondary')+saveButton('确认删除'),()=>{mutate('remove',{id:Number(id)},'已删除');closeSheet()});break}
 case 'profile':profile(id);break;
 case 'reviewMode':modal('整理卡片展示',field('展示方式',select('reviewMode',{live:'回复下方显示',batch:'整理后打开批量确认'},S.options.reviewMode||'live')),saveButton('保存'),f=>{prefs({reviewMode:f.get('reviewMode')});closeSheet()});break;
 case 'chatSchedule':chatSchedule();break;
 case 'switch':if(id==='modelSchedule'){mutate('calendarSharing',{schedule:!S.options.modelSchedule,calendar:false});break}prefs({[id]:['habits','navSchedule'].includes(id)?S.options[id]===false:!S.options[id]});break;
 case 'reviewOptions':{
 const o=S.options;
 modal('晚间复盘与免打扰',checkline('review','每天提醒我复盘',!!o.review)+field('复盘时间',input('reviewTime',o.reviewTime||'21:30','time','required'))+checkline('quiet','免打扰时段内跳过复盘通知',!!o.quiet)+group(field('免打扰开始',input('quietStart',o.quietStart||'23:00','time','required')),field('免打扰结束',input('quietEnd',o.quietEnd||'07:30','time','required'))),saveButton('保存'),f=>{mutate('reviewOptions',{options:{...o,review:f.has('review'),reviewTime:f.get('reviewTime'),quiet:f.has('quiet'),quietStart:f.get('quietStart'),quietEnd:f.get('quietEnd')}},'提醒策略已保存');closeSheet()});break;
 }
 case 'reviewPanel':reviewPanel();break;
 case 'defer':{
 const i=byId(id),tomorrow=day(1),base=moment(i),update={...i};
 const next=new Date(base);
 next.setFullYear(tomorrow.getFullYear(),tomorrow.getMonth(),tomorrow.getDate());
 const delta=next.getTime()-base;
 function shifted(value){
   const d=new Date(Date.parse(value)+delta);
   const fraction=d.getMilliseconds()?'.'+String(d.getMilliseconds()).padStart(3,'0'):'';
   return local(d)+(d.getSeconds()||fraction?':'+pad(d.getSeconds())+fraction:'');
 }
 if(i.startAt)update.startAt=shifted(i.startAt);
 if(i.endAt)update.endAt=shifted(i.endAt);
 if(i.planDate)update.planDate=ymd(tomorrow);
 if(i.due)update.due=i.due+delta;
 if(!base)update.planDate=ymd(tomorrow);
 mutate('edit',{item:update},'已顺延到明天');if(sheet.open)reviewPanel();break;
 }
 case 'breakdown':{const i=byId(id);if(!S.text.active)throw Error('请先在设置中接入文本模型');closeSheet();nav('chat');replyTarget=i.id;$('#input').value='请帮我把这件事拆成可执行的小步骤，整理为一张清单。';send();break}
 case 'permission':api('permission');break;
 case 'exact':if(S.exact)notify('已允许准时提醒');else api('exact');break;
 case 'semester':if(S.nativeTimetable){api('openTimetable',{route:'semester'});break}modal('学期开始日期',field('开学第一周的日期',input('semester',S.options.semester,'date','required')),saveButton('保存'),f=>{prefs({semester:f.get('semester')},'已更新课程安排');closeSheet()});break;
 case 'theme':modal('界面主题',field('外观',select('theme',{system:'跟随系统',light:'浅色',dark:'深色'},S.options.theme||'system')),saveButton('应用'),f=>{prefs({theme:f.get('theme')});closeSheet()});break;
 case 'categories':modal('分类管理',categories().map(c=>setting(c,'','editCategory',c)).join(''),btn('新增分类','editCategory','','primary'));break;
 case 'editCategory':{
 id=id||'';
 const current=S.categoryDefs.find(c=>c.name===id),pos=Math.max(0,categories().indexOf(id));
 const content=field('分类名称',input('name',id,'text','maxlength="32" required'))+field('配色',select('color',{blue:'蓝色',indigo:'靛青',green:'青绿',violet:'紫色',amber:'琥珀',rose:'玫瑰'},current?.color||'blue'))+field('排列位置',input('position',id?pos+1:S.categoryDefs.length+1,'number',`min="1" max="${categories().length+1}" required`));
 modal(id?'编辑分类':'新建自定义分类',id?content:field('分类名称',input('name','','text','maxlength="32" required placeholder="例如：毕业设计、旅行计划、副业"')),saveButton(id?'保存分类':'创建分类'),f=>{const name=f.get('name').trim();mutate('category',{old:id,name,color:f.get('color')||'blue',position:f.has('position')?Number(f.get('position'))-1:S.categoryDefs.length},'已保存分类');if(cat===id)cat=name;closeSheet()});break;
 }
 case 'persona':{
 const presets={'高效秘书':'简洁、具体地提取行动和细节。','温暖陪伴':'用温柔和有耐心的语气回应。','严厉督促':'直接指出尚待落实的行动，语气坚定。','自定义':'使用我的自定义风格。'};
 modal('对话人设',field('人设',select('persona',Object.fromEntries(Object.keys(presets).map(k=>[k,k])),S.options.persona||'高效秘书'))+field('补充要求',area('custom',S.options.personaCustom||''))+'<details class="prompt-preview"><summary>预览 Markdown</summary><div></div></details>',saveButton('保存'),f=>{const name=f.get('persona'),custom=f.get('custom').trim();prefs({persona:name,personaCustom:custom,prompt:presets[name]+' '+custom});closeSheet()});
 const preview=$('.prompt-preview');
 const render=()=>{if(preview.open)preview.querySelector('div').innerHTML=markdownDocument($('#sheetForm').elements.custom.value)};
 preview.addEventListener('toggle',render);$('#sheetForm').elements.custom.addEventListener('input',render);
 break}
 case 'calendar':{const i=byId(id);api('calendar',{title:i.title,location:i.location||'',at:moment(i),end:Date.parse(i.endAt)||0});break}
 case 'export':exportDialog(id);break;
 }}
