const {test}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const {JSDOM,VirtualConsole}=require('jsdom');
const script=fs.readFileSync(path.join(__dirname,'../src/main/resources/static/mistakes.js'),'utf8');
function fixture(name='review',options={}){
 const errors=[];const vc=new VirtualConsole();vc.on('jsdomError',e=>errors.push(e.message));
 const dom=new JSDOM(fs.readFileSync(path.join(__dirname,'fixtures/mistakes-'+name+'.html'),'utf8').replace(/<script>[\s\S]*?<\/script>/g,''),{url:'http://127.0.0.1:8080/mistakes?id='+(name==='new'?'':'1'),runScripts:'outside-only',virtualConsole:vc,pretendToBeVisual:true});
 const w=dom.window,d=w.document;w.HTMLElement.prototype.scrollIntoView=function(){};w.confirm=()=>options.confirm!==false;
 w.fetch=options.fetch||(async()=>({ok:true,json:async()=>({text:'Imported question',warning:'Check symbols.'})}));
 const timers=[];if(options.timers)w.setTimeout=(fn,delay)=>{timers.push(fn);return timers.length;};
 w.eval(script);
 return {w,d,timers,step:()=>Number(d.querySelector('.mistake-step:not([hidden])').dataset.mstep),click:s=>{const e=d.querySelector(s);assert.ok(e,s);e.click();},value:(s,v)=>{const e=d.querySelector(s);e.value=v;e.dispatchEvent(new w.Event('input',{bubbles:true}));},close(){assert.deepEqual(errors,[]);w.close();}};
}
test('new assignment shows one step, clear progress, and stops Next before instructions are saved',()=>{
 const f=fixture('new');assert.equal(f.step(),1);assert.equal(f.d.querySelectorAll('.mistake-step:not([hidden])').length,1);f.click('[data-mnext="2"]');assert.equal(f.step(),1);assert.match(f.d.querySelector('#mistake-notice').textContent,/instructions first/);f.close();
});
test('review opens in correct step and Back/Next keep a single visible step',()=>{
 const f=fixture();assert.equal(f.step(),3);f.click('[data-mgo="2"]');assert.equal(f.step(),2);f.click('[data-mnext="3"]');assert.equal(f.step(),3);f.click('[data-mnext="4"]');assert.equal(f.step(),4);assert.equal(f.d.querySelector('.wizard-nav [aria-current="step"]').dataset.mgo,'4');f.close();
});
test('Next protects typed instructions and counter includes all input sections',()=>{
 const f=fixture();f.click('[data-mgo="1"]');f.value('[name="instructions"]','Unsaved instructions');f.click('[data-mnext="2"]');assert.equal(f.step(),1);assert.match(f.d.querySelector('#mistake-notice').textContent,/Save your current/);assert.match(f.d.querySelector('#character-budget').textContent,/12,000/);f.close();
});
test('declining discard keeps answers while accepting discard restores saved text',()=>{
 const f=fixture('review',{confirm:false});f.click('[data-mgo="2"]');f.value('[name="answers"]','Changed');f.click('[data-mgo="1"]');assert.equal(f.step(),2);assert.equal(f.d.querySelector('[name="answers"]').value,'Changed');f.w.confirm=()=>true;f.click('[data-mgo="1"]');assert.equal(f.step(),1);f.click('[data-mgo="2"]');assert.equal(f.d.querySelector('[name="answers"]').value,'Q1: 5');f.close();
});
test('rejected answers stay protected even when returned as default HTML values',()=>{
 const f=fixture('error');assert.equal(f.step(),2);assert.equal(f.d.querySelector('[name="answers"]').value,'unsaved longer answer');f.click('[data-mnext="3"]');assert.equal(f.step(),2);f.close();
});
test('editing practice fields replaces fields in the card and Cancel restores AI suggestion',()=>{
 const f=fixture();const fields=f.d.querySelector('[data-feedback-fields]');assert.ok(fields.hidden&&fields.disabled);f.click('[data-edit-feedback]');assert.ok(!fields.hidden&&!fields.disabled);assert.ok(f.d.querySelector('[name="item"]').checked);f.value('[name="topic_0"]','Edited topic');f.click('[data-cancel-feedback]');assert.ok(fields.hidden&&fields.disabled);assert.equal(f.d.querySelector('[name="topic_0"]').value,'Addition');f.close();
});
test('saving feedback requires a user selection and never silently selects AI mistakes',()=>{
 const f=fixture();assert.equal(f.d.querySelectorAll('[name="item"]:checked').length,0);const event=new f.w.Event('submit',{bubbles:true,cancelable:true});f.d.querySelector('#save-feedback').dispatchEvent(event);assert.ok(event.defaultPrevented);assert.match(f.d.querySelector('#mistake-notice').textContent,/Select at least one/);f.close();
});
test('oversized combined text blocks saving instead of truncating it',()=>{
 const f=fixture();f.click('[data-mgo="2"]');f.value('[name="answers"]','x'.repeat(12001));const form=f.d.querySelector('[name="answers"]').form;const event=new f.w.Event('submit',{bubbles:true,cancelable:true});form.dispatchEvent(event);assert.ok(event.defaultPrevented);assert.ok(f.d.querySelector('#character-budget').classList.contains('over-limit'));assert.equal(f.d.querySelector('[name="answers"]').value.length,12001);f.close();
});
async function upload(f,textarea='instructions'){
 const input=f.d.querySelector('[data-import="'+textarea+'"]');Object.defineProperty(input,'files',{configurable:true,value:[new f.w.File(['Question'],'assignment.txt',{type:'text/plain'})]});input.dispatchEvent(new f.w.Event('change',{bubbles:true}));await new Promise(r=>setImmediate(r));
}
test('successful local file upload puts extracted text in preview without auto-submitting',async()=>{
 const f=fixture('new');await upload(f);assert.equal(f.d.querySelector('[name="instructions"]').value,'Imported question');assert.match(f.d.querySelector('#import-note-instructions').textContent,/Check symbols/);assert.equal(f.step(),1);assert.equal(f.d.querySelector('form.mistake-draft button').disabled,false);f.close();
});
test('failed extraction leaves previous text intact and restores submit control',async()=>{
 const f=fixture('review',{fetch:async()=>({ok:false,json:async()=>({error:'No selectable text'})})});f.click('[data-mgo="1"]');await upload(f);assert.equal(f.d.querySelector('[name="instructions"]').value,'Q1: Find 2 + 2.');assert.match(f.d.querySelector('#import-note-instructions').textContent,/No selectable text/);assert.equal(f.d.querySelector('form.mistake-draft button').disabled,false);f.close();
});
test('upload in progress prevents leaving and saving until preview finishes',async()=>{
 let resolve;const f=fixture('new',{fetch:()=>new Promise(r=>resolve=r)});await upload(f);f.click('[data-mgo="2"]');assert.equal(f.step(),1);assert.match(f.d.querySelector('#mistake-notice').textContent,/finish loading/);resolve({ok:true,json:async()=>({text:'Ready'})});await new Promise(r=>setImmediate(r));assert.equal(f.d.querySelector('[name="instructions"]').value,'Ready');f.close();
});
test('practice self-check submits the selected result and protects unsaved attempts',()=>{
 const f=fixture();f.click('[data-mgo="4"]');f.value('[name="retryAnswer"]','My attempt');const unload=new f.w.Event('beforeunload',{cancelable:true});f.w.dispatchEvent(unload);assert.ok(unload.defaultPrevented);const button=f.d.querySelector('.practice-form button[value="CORRECT"]');const submit=new f.w.SubmitEvent('submit',{bubbles:true,cancelable:true,submitter:button});button.form.dispatchEvent(submit);assert.equal(button.disabled,false);assert.equal(button.name,'result');assert.equal(button.value,'CORRECT');f.close();
});

test('discard after rejected save restores actual saved answers rather than rejected defaults',()=>{
 const f=fixture('error');f.click('[data-mgo="1"]');f.click('[data-mgo="2"]');assert.equal(f.d.querySelector('[name="answers"]').value,'Q1: 5');f.click('[data-mnext="3"]');assert.equal(f.step(),3);f.close();
});

test('saved PDF shows every page with zoom links and a retained document token',()=>{
 const f=fixture('pdf');assert.equal(f.step(),1);assert.equal(f.d.querySelectorAll('[data-pdf-preview]:not([hidden]) img').length,2);assert.equal(f.d.querySelector('[name="instructions"]').required,false);assert.ok(f.d.querySelector('[name="instructionsDocument"]').value);assert.equal(f.d.querySelector('.pdf-pages a').target,'_blank');f.close();
});
test('PDF upload creates full page previews and requires saving before Next',async()=>{
 let calls=0;const token='12345678-1234-1234-1234-123456789abc';
 const f=fixture('new',{fetch:async url=>{calls++;assert.equal(url,'/mistakes/import');return {ok:true,json:async()=>({text:'[Attached PDF: graph.pdf — all 2 pages]',warning:'All pages included',document:{token,name:'graph.pdf',pages:2}})};}});
 await upload(f);assert.equal(f.d.querySelector('[name="instructionsDocument"]').value,token);assert.equal(f.d.querySelectorAll('[data-pdf-preview]:not([hidden]) img').length,2);assert.equal(calls,1);f.click('[data-mnext="2"]');assert.equal(f.step(),1);f.close();
});
test('discarding PDF removal restores saved page previews and token',()=>{
 const f=fixture('pdf');const token=f.d.querySelector('[name="instructionsDocument"]').value;f.click('[data-remove-document]');assert.equal(f.d.querySelector('[name="instructionsDocument"]').value,'');f.click('[data-mnext="2"]');assert.equal(f.step(),1);f.click('[data-mgo="2"]');f.click('[data-mgo="1"]');assert.equal(f.d.querySelector('[name="instructionsDocument"]').value,token);assert.equal(f.d.querySelectorAll('[data-pdf-preview]:not([hidden]) img').length,2);f.close();
});
test('discard after a PDF form error removes only the unsaved attachment',()=>{
 const f=fixture('pdf-error');assert.ok(f.d.querySelector('[name="instructionsDocument"]').value);f.click('[data-mgo="2"]');f.click('[data-mgo="1"]');assert.equal(f.d.querySelector('[name="instructionsDocument"]').value,'');assert.equal(f.d.querySelectorAll('[data-pdf-preview]:not([hidden]) img').length,0);assert.equal(f.d.querySelector('[name="instructions"]').value,'Q1: Find 2 + 2.');f.close();
});
test('pending check displays page-reading progress from server polling',async()=>{
 const f=fixture('pdf-pending',{timers:true,fetch:async()=>({ok:true,json:async()=>({status:'GRADING',progress:'Reading PDF page 2 of 2.'})})});assert.equal(f.step(),3);assert.equal(f.timers.length,1);await f.timers.shift()();assert.match(f.d.querySelector('#grading-connection').textContent,/page 2 of 2/);assert.equal(f.timers.length,1);f.close();
});
