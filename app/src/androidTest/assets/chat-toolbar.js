(() => {
  const check=(ok,message)=>{if(!ok)throw Error(message)};
  const header=$('.chat-header'),composer=$('.composer-row');
  const rect=el=>el.getBoundingClientRect();
  const inside=(el,parent)=>rect(el).left>=rect(parent).left-1 && rect(el).right<=rect(parent).right+1;
  function open(trigger){
    const button=$('#view-chat [data-a="'+trigger+'"]');
    check(button && rect(button).height>=44 && inside(button,$('#view-chat')),trigger+' target');
    button.focus();button.click();
    check(sheet.open && $('#sheetTitle').textContent,'dialog open '+trigger);
    return button;
  }
  function choice(a){
    const button=sheet.querySelector('[data-a="'+a+'"]');
    check(button && rect(button).height>=44 && inside(button,sheet),a+' reachable');return button;
  }
  const draft=$('#input');draft.value='测试草稿';
  try {
    for(const control of [...header.querySelectorAll('button'),...composer.querySelectorAll('button')]){
      check(rect(control).width>=44 && rect(control).height>=44 && inside(control,$('#view-chat')),'target bounds');
    }
    check(rect(header).height<=58 && rect(draft).width>=110,'compact layout');
    check(rect(draft).right<=rect($('.send-btn')).left && rect($('.add-material')).right<=rect(draft).left,'composer overlap');
    open('chatSchedule');check(!!$('#shareSchedule'),'schedule option');goBack();
    for(const [act,target] of [['sessionHistory','[data-a=searchHistory]'],['batch','#sheetTitle'],['persona','select[name=persona]'],['profile','#testProfile']]){
      open('chatOptions');choice(act).click();check(sheet.open && sheet.querySelector(target),'open '+act);goBack();
    }
    for(const [act,target] of [['paste','textarea[name=external]'],['attach','input[name=url]']]){
      const plus=open('chatMaterials');
      choice('image');choice('chooseFile');choice(act).click();
      check(sheet.open && sheet.querySelector(target),'open '+act);
      goBack();check(!sheet.open && document.activeElement===plus,'return focus '+act);
    }
    const file=S.file;
    try {
      S.file='很长的文件名'.repeat(25)+'.pdf';renderChat();
      const pill=$('#attachment [data-a=unfile]');
      check(inside(pill,composer.parentElement) && rect(pill.lastElementChild).width>5,'long file remove button');
    }finally{S.file=file;renderChat();}
    const session=S.session;
    try{
      S.session=S.currentSession+1;renderChat();
      check($('#chatComposer').hidden && $('#chatSchedule').hidden && !$('#historyFooter').hidden,'history readonly');
      open('chatOptions');check(!sheet.querySelector('[data-a=batch]') && choice('sessionHistory'),'history options');goBack();
    }finally{S.session=session;renderChat();}
    check(draft.value==='测试草稿','draft changed');
    window.toolbarVerified=true;
  }finally{closeSheet();draft.value='';}
})();
