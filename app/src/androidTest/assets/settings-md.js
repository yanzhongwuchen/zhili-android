function expect(test,reason){if(!test)throw Error(reason);}
action('theme');
const themeField=sheet.querySelector('[name=theme]');
themeField.nextElementSibling.click();
expect(choiceDialog.open && choiceDialog.querySelectorAll('.choice-option').length===3,'theme list');
expect(goBack()&&sheet.open&&!choiceDialog.open,'back to parent form');
themeField.nextElementSibling.click();
choiceDialog.querySelector('.choice-option[aria-pressed=true]').click();
$('#sheetForm').requestSubmit();
expect(!sheet.open,'saved appearance');
action('reviewOptions');
const timeField=sheet.querySelector('[name=reviewTime]');
timeField.nextElementSibling.click();
const clockForm=choiceDialog.querySelector('form');
clockForm.elements.hour.value='7';clockForm.elements.minute.value='05';
clockForm.requestSubmit();
expect(new FormData($('#sheetForm')).get('reviewTime')==='07:05','time value');
goBack();
action('profile','text');
const provider=sheet.querySelector('[name=provider]');
provider.nextElementSibling.click();
choiceDialog.querySelectorAll('.choice-option')[1].click();
expect(provider.value==='aliyun'&&sheet.querySelector('[name=base]').value.includes('dashscope'),'provider binding');
goBack(); action('persona');
sheet.querySelector('[name=custom]').value='**简洁**';
const preview=sheet.querySelector('.prompt-preview');
preview.open=true;preview.dispatchEvent(new Event('toggle'));
expect(preview.querySelector('strong')?.textContent==='简洁','prompt preview');
goBack();
const notes=['## 更新内容','','- **设置**统一主题','  - 选择面板','- [x] 已完成','','| 模块 | 变化 |','| --- | --- |','| 更新 | 离线公告 |','','> 在设置中查看。','','~~~html','<div>示例</div>','~~~','','[项目主页](https://github.com/yanzhongwuchen/zhili-android)'].join('\n');
updatePanel(()=>({phase:'idle',version:'1.2.7',notes,message:'正式版公告',query:'auto',download:'GitHub'}));
const doc=sheet.querySelector('#releaseNotes .journal-md');
expect(doc.querySelector('li li')&&doc.querySelector('li strong')&&doc.querySelector('tbody td')&&
       doc.querySelector('blockquote')&&doc.querySelector('pre code').textContent.includes('<div>')&&
       doc.querySelector('a').getAttribute('href').startsWith('https://')&&doc.textContent.includes('☑'),'release blocks');
const fixture=document.createElement('div');
fixture.innerHTML=markdownDocument('说明 <b>原文</b>。 ![图](https://example.org/image) [本地文件](file:///sample)');
expect(!fixture.querySelector('b,img,a'),'inert original markup');
expect(document.documentElement.scrollWidth<=innerWidth+1,'document horizontal overflow');
