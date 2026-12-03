/* Keep form values and change handlers on their original controls. */
'use strict';
const choiceDialog=document.querySelector('#settingsChoice');
let choiceTrigger=null;
const choiceButtons=new Map();
function closeChoice(){
  if(!choiceDialog.open)return false;
  choiceDialog.close();
  return true;
}
choiceDialog.querySelector('.sheet-handle').onclick=closeChoice;
choiceDialog.addEventListener('click',e=>{if(e.target===choiceDialog&&e.clientY<choiceDialog.getBoundingClientRect().top)closeChoice();});
choiceDialog.addEventListener('close',()=>{
  if(choiceDialog.open)return;
  if(choiceTrigger?.isConnected&&sheet.open)choiceTrigger.focus({preventScroll:true});
  choiceTrigger=null;
  $('#choiceBody').replaceChildren();
});
function syncSheetChoices(){
  for(const [field,button] of choiceButtons){
    if(!field.isConnected){choiceButtons.delete(field);continue;}
    const value=field.tagName==='SELECT'?field.selectedOptions[0]?.textContent:field.value;
    const text=value||'请选择';
    if(button.textContent!==text)button.textContent=text;
    button.disabled=field.disabled;
    button.setAttribute('aria-label',button.dataset.label+'，'+text);
  }
}
function prepareSheetChoices(){
  choiceButtons.clear();
  const fields=$('#sheetBody').querySelectorAll('select.form-select,input[type=time]');
  fields.forEach((field,index)=>{
    const label=field.closest('label');
    const title=label?.querySelector('.form-label')?.textContent || field.getAttribute('aria-label') || '请选择';
    const button=document.createElement('button');
    button.type='button';button.className='form-select journal-choice';button.id='sheet-choice-'+index;
    button.dataset.label=title;button.setAttribute('aria-haspopup','dialog');
    if(label)label.htmlFor=button.id;
    field.classList.add('choice-source');
    field.after(button);choiceButtons.set(field,button);
    button.onclick=()=>openSheetChoice(field,button);
  });
  syncSheetChoices();
}
function openSheetChoice(field,button){
  if(field.disabled)return;
  choiceTrigger=button;
  $('#choiceTitle').textContent=button.dataset.label;
  const body=$('#choiceBody');
  body.replaceChildren();
  function commit(value){
    if(!field.isConnected || field.disabled){closeChoice();return;}
    field.value=value;
    field.dispatchEvent(new Event('input',{bubbles:true}));
    field.dispatchEvent(new Event('change',{bubbles:true}));
    syncSheetChoices();closeChoice();
  }
  if(field.tagName==='SELECT'){
    const list=document.createElement('div');
    list.className='choice-options';
    for(const option of field.options){
      const item=document.createElement('button');
      item.type='button';item.className='choice-option';item.textContent=option.textContent;
      item.disabled=option.disabled;item.setAttribute('aria-pressed',String(option.selected));
      item.onclick=()=>commit(option.value);list.append(item);
    }
    body.append(list);
  }else{
    const [hour,minute]=(field.value||'00:00').split(':');
    const form=document.createElement('form');form.className='time-choice';
    form.innerHTML='<div class="grid2"><label class="form-group"><span class="form-label">小时</span><input class="form-input" name="hour" inputmode="numeric" maxlength="2" pattern="([01]?[0-9]|2[0-3])" required></label><label class="form-group"><span class="form-label">分钟</span><input class="form-input" name="minute" inputmode="numeric" maxlength="2" pattern="[0-5]?[0-9]" required></label></div><button class="primary-btn" type="submit">确定</button>';
    form.elements.hour.value=hour;form.elements.minute.value=minute;
    form.onsubmit=e=>{e.preventDefault();commit(form.elements.hour.value.padStart(2,'0')+':'+form.elements.minute.value.padStart(2,'0'));};
    body.append(form);
  }
  choiceDialog.showModal();
  const selected=body.querySelector('[aria-pressed=true]');
  if(selected){selected.focus({preventScroll:true});selected.scrollIntoView({block:'nearest'});}
}
$('#sheetBody').addEventListener('change',syncSheetChoices);
