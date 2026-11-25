const {test}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const {JSDOM,VirtualConsole}=require('jsdom');
const sourceRoot=path.resolve(__dirname,'../src/main/resources/static');
function fixture(name='saved',hash='',options={}){
 const errors=[];const virtualConsole=new VirtualConsole();
 virtualConsole.on('jsdomError',e=>errors.push(e.message));
 const dom=new JSDOM(fs.readFileSync(path.join(__dirname,'fixtures',name+'.html'),'utf8').replace(/<script>[\s\S]*?<\/script>/g,''),{
  url:'http://localhost/'+hash,runScripts:'outside-only',pretendToBeVisual:true,virtualConsole,
  beforeParse(window){
   window.HTMLElement.prototype.scrollIntoView=function(){};
   window.confirm=()=>options.confirm!==false;
   if(options.noStorage){window.Storage.prototype.getItem=()=>{throw new Error('storage disabled')};window.Storage.prototype.setItem=()=>{throw new Error('storage disabled')};}
  }
 });
 const w=dom.window,d=w.document;
 w.eval(fs.readFileSync(path.join(sourceRoot,'inline-editing.js'),'utf8'));
 w.eval(fs.readFileSync(path.join(sourceRoot,'guided.js'),'utf8'));
 const step=()=>Number(d.querySelector('.step-panel:not([hidden])')?.dataset.step);
 const click=selector=>{const e=d.querySelector(selector);assert.ok(e,selector);e.click();};
 const value=(selector,value)=>{const e=d.querySelector(selector);e.value=value;e.dispatchEvent(new w.Event('input',{bubbles:true}));};
 return {w,d,step,click,value,errors,close(){assert.deepEqual(errors,[]);w.close();}};
}
test('first use shows only exam step and blocks Next until an exam is saved',()=>{
 const f=fixture('empty');assert.equal(f.step(),1);assert.equal(f.d.querySelectorAll('.step-panel:not([hidden])').length,1);
 f.click('[data-next-step="2"]');assert.equal(f.step(),1);assert.match(f.d.querySelector('.wizard-warning').textContent,/first exam/);f.close();
});
test('saved topic route selects the matching exam without showing other exams topics',()=>{
 const f=fixture('saved','#topics-exam-2');assert.equal(f.step(),2);assert.equal(f.d.querySelector('#topic-exam-selector').value,'2');
 assert.equal(f.d.querySelectorAll('.topic-card:not([hidden])').length,1);assert.match(f.d.querySelector('.topic-card:not([hidden])').textContent,/Physics/);f.close();
});
test('Back and Next traverse the four steps and update progress and URL',()=>{
 const f=fixture('saved','#topics-exam-1');f.click('[data-next-step="3"]');assert.equal(f.step(),3);f.click('[data-next-step="4"]');assert.equal(f.step(),4);
 assert.equal(f.w.location.hash,'#study-plan');assert.equal(f.d.querySelector('[aria-current="step"]').dataset.goStep,'4');f.click('[data-prev-step="3"]');assert.equal(f.step(),3);f.close();
});
test('an exam without topics cannot silently advance using Next',()=>{
 const f=fixture('saved','#topics-exam-2');f.click('[data-next-step="3"]');assert.equal(f.step(),2);assert.match(f.d.querySelector('.wizard-warning').textContent,/at least one topic/);f.close();
});
test('Next protects unsaved entries and Clear fields makes it possible to continue',()=>{
 const f=fixture('saved','#topics-exam-1');f.value('.topic-card:not([hidden]) .topic-form input[name="name"]','Unsaved topic');
 f.click('[data-next-step="3"]');assert.equal(f.step(),2);assert.match(f.d.querySelector('.wizard-warning').textContent,/aren’t saved/);
 f.click('.topic-card:not([hidden]) [data-clear-form]');f.click('[data-next-step="3"]');assert.equal(f.step(),3);f.close();
});
test('declining a step change retains unsaved entries',()=>{
 const f=fixture('saved','#topics-exam-1',{confirm:false});f.value('.topic-card:not([hidden]) .topic-form input[name="name"]','Unsaved');f.click('[data-go-step="1"]');
 assert.equal(f.step(),2);assert.equal(f.d.querySelector('.topic-card:not([hidden]) .topic-form input[name="name"]').value,'Unsaved');f.close();
});
test('accepting a step change clears unsaved add-form fields',()=>{
 const f=fixture('saved','#topics-exam-1');f.value('.topic-card:not([hidden]) .topic-form input[name="name"]','Unsaved');f.click('[data-go-step="1"]');assert.equal(f.step(),1);
 f.click('[data-go-step="2"]');assert.equal(f.d.querySelector('.topic-card:not([hidden]) .topic-form input[name="name"]').value,'');f.close();
});
test('server topic errors reopen the correct exam and Cancel restores saved values',()=>{
 const f=fixture('topic-error');assert.equal(f.step(),2);assert.equal(f.d.querySelector('#topic-exam-selector').value,'1');
 assert.equal(f.d.querySelector('.topic-row input[name="minutes"]').value,'29');f.click('.topic-row [data-cancel-edit]');assert.equal(f.d.querySelector('.topic-row input[name="minutes"]').value,'90');
 assert.equal(f.d.querySelector('.topic-row').dataset.editing,'false');f.close();
});
test('an unsaved rejected time window cannot be skipped using Next',()=>{
 const f=fixture('window-error');assert.equal(f.step(),3);assert.equal(f.d.querySelector('#window-form [name="minutes"]').value,'500');
 f.click('[data-next-step="4"]');assert.equal(f.step(),3);f.click('#window-form [data-clear-form]');f.click('[data-next-step="4"]');assert.equal(f.step(),4);f.close();
});
test('rejected add-topic values are protected and can be cleared',()=>{
 const f=fixture('topic-add-error');assert.equal(f.step(),2);f.click('[data-next-step="3"]');assert.equal(f.step(),2);
 f.click('.topic-card:not([hidden]) [data-clear-form]');f.click('[data-next-step="3"]');assert.equal(f.step(),3);f.close();
});
test('existing date explains that its daily limit will be kept',()=>{
 const f=fixture('saved','#availability');f.value('#window-form [name="date"]','2030-11-19');assert.match(f.d.querySelector('#window-budget-help').textContent,/30-minute limit/);f.close();
});
test('new date explains the default limit using the entered window length',()=>{
 const f=fixture('saved','#availability');f.value('#window-form [name="date"]','2030-11-20');f.value('#window-form [name="start"]','18:00');f.value('#window-form [name="end"]','20:00');
 assert.match(f.d.querySelector('#window-budget-help').textContent,/120 minutes/);f.close();
});
test('new-exam errors return to step one and keep the name',()=>{
 const f=fixture('exam-error','#study-plan');assert.equal(f.step(),1);assert.equal(f.d.querySelector('form[action="/exams"] input[name="name"]').value,'My exam');f.close();
});
test('blocked browser storage does not break navigation',()=>{
 const f=fixture('saved','#topics-exam-1',{noStorage:true});assert.equal(f.step(),2);f.click('[data-next-step="3"]');assert.equal(f.step(),3);f.close();
});
test('malformed fragments recover without JavaScript errors',()=>{
 const f=fixture('saved','#%xx');assert.equal(f.step(),1);f.close();
});

test('successful save shows a clear notice and keeps the saved-day anchor',()=>{
 const f=fixture('saved','?saved=time#availability-2030-11-19');
 assert.equal(f.step(),3);assert.equal(f.d.querySelector('#save-message').hidden,false);
 assert.match(f.d.querySelector('#save-message').textContent,/Study time saved/);
 assert.equal(f.w.location.hash,'#availability-2030-11-19');assert.equal(f.w.location.search,'');
 f.click('[data-next-step="4"]');assert.equal(f.d.querySelector('#save-message').hidden,true);f.close();
});
