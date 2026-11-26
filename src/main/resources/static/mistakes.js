(() => {
    const sections = [...document.querySelectorAll('.mistake-step[data-mstep]')];
    if (sections.length !== 4) return;
    let active = Number(document.body.dataset.mstep) || 1;
    let submitting = false;
    let importing = false;
    let feedbackReady = false;
    const assignmentId = document.body.dataset.assignmentId;
    const section = () => sections.find(element => Number(element.dataset.mstep) === active);
    function notice(text, bad = false) {
        const element = document.getElementById('mistake-notice');
        element.textContent = text; element.hidden = false;
        element.classList.toggle('mistake-warning', bad);
        if (bad) { element.tabIndex = -1; element.focus(); }
    }
    function dirty() {
        const forms = [...section().querySelectorAll('form.mistake-draft, form.practice-form, form.grade-action, #save-feedback')];
        return forms.some(form => form.dataset.serverError === 'true' || [...form.elements].some(field => {
            if(field.hasAttribute('data-document-token') && !field.matches(':disabled')) return field.value !== field.dataset.savedValue;
            if (field.matches(':disabled') || !['INPUT', 'TEXTAREA', 'SELECT'].includes(field.tagName) || ['hidden','submit','file'].includes(field.type)) return false;
            if (field.type === 'checkbox') return field.checked !== field.defaultChecked;
            return field.value !== field.defaultValue;
        }));
    }
    function leave() {
        if (importing) { notice('Wait for the file to finish loading before changing steps.', true); return false; }
        return !dirty() || window.confirm('You have unsaved entries. Leave this step and discard them?');
    }
    function show(step, focus = true) {
        if (![1,2,3,4].includes(step)) step = 1;
        if (step === 3 && feedbackReady) {
            location.href = '/mistakes?id=' + encodeURIComponent(assignmentId) + '&step=3'; return;
        }
        active = step;
        sections.forEach(element => { element.hidden = Number(element.dataset.mstep) !== active; });
        document.querySelectorAll('.wizard-nav [data-mgo]').forEach(link => {
            if (Number(link.dataset.mgo) === active) link.setAttribute('aria-current','step');
            else link.removeAttribute('aria-current');
        });
        const url = new URL(location.href); url.searchParams.set('step',String(active));
        history.replaceState(null,'',url.pathname + url.search);
        const budget = document.getElementById("character-budget"); if (budget) budget.hidden = active > 2;
        if (focus) { section().querySelector('h2')?.focus({preventScroll:true}); document.querySelector('.wizard-nav').scrollIntoView({block:'start'}); }
    }
    document.addEventListener('click', event => {
        if (!(event.target instanceof Element)) return;
        const remove = event.target.closest('[data-remove-document]');
        if(remove){
            const container=remove.closest('[data-document-role]');
            const token=container.querySelector('[data-document-token]');token.value='';
            container.querySelector('[data-pdf-preview]').hidden=true;
            const text=container.querySelector('textarea');
            if(/^\[Attached PDF: .* — all \d+ pages\]$/.test(text.value))text.value='';
            text.required=container.dataset.documentRole!=='rubric';
            countCharacters();return;
        }
        const edit = event.target.closest('[data-edit-feedback]');
        const cancel = event.target.closest('[data-cancel-feedback]');
        if (edit || cancel) {
            const item = (edit || cancel).closest('.feedback-item');
            const fields = item.querySelector('[data-feedback-fields]');
            if (cancel) {
                fields.querySelectorAll('input,textarea').forEach(field => { field.value = field.dataset.originalValue ?? field.defaultValue; });
                fields.hidden = true; fields.disabled = true;
            } else {
                fields.hidden = false; fields.disabled = false;
                item.querySelector('[name="item"]').checked = true;
                fields.querySelector('input')?.focus();
            }
            updateSelection();
            return;
        }
        const overview = event.target.closest('.review-overview a');
        if (overview) {
            event.preventDefault();
            const group = document.getElementById(overview.hash.slice(1));
            if (group) { group.open = true; group.scrollIntoView({block:"start"}); const summary=group.querySelector("summary"); summary?.focus({preventScroll:true}); }
            return;
        }
        const control = event.target.closest('[data-mgo], [data-mnext]');
        if (!control) return;
        event.preventDefault();
        const next = Number(control.dataset.mgo || control.dataset.mnext);
        if (control.hasAttribute('data-mnext')) {
            if (importing || dirty()) { notice('Save your current entries before choosing Next.',true); return; }
            if (next < 4 && !assignmentId) { notice('Save the assignment instructions first.',true); return; }
            if (next === 3 && !document.querySelector('[name="answers"]').value.trim()) { notice('Save your answers before asking for feedback.',true); return; }
        } else if (!leave()) return;
        if (dirty()) {
            // Discarding resets the form instead of leaving hidden, unsaved entries behind.
            section().querySelectorAll('form').forEach(form => {
                form.reset(); form.dataset.serverError = 'false';
                form.querySelectorAll('[data-saved-value]').forEach(field => {
                    field.value = field.defaultValue = field.dataset.savedValue;
                });
                form.querySelectorAll('[data-document-role]').forEach(container=>{
                    const preview=container.querySelector('[data-pdf-preview]');
                    preview.innerHTML=container.querySelector('[data-saved-document]').innerHTML;
                    preview.hidden=!container.querySelector('[data-document-token]').value;
                    container.querySelector('textarea').required=container.dataset.documentRole!=='rubric' && preview.hidden;
                });
                form.querySelectorAll('[data-feedback-fields]').forEach(fields => {
                    fields.hidden = true; fields.disabled = true;
                    fields.querySelectorAll('input,textarea').forEach(field => {
                        field.value = field.defaultValue = field.dataset.originalValue;
                    });
                });
                form.querySelectorAll('[name="item"]').forEach(field => { field.checked=false; field.defaultChecked=false; });
            });
        }
        document.getElementById('mistake-notice').hidden = true;
        countCharacters(); updateSelection(); show(next);
    });
    document.getElementById('assignment-picker')?.addEventListener('change', event => {
        if (!leave()) { event.target.value = assignmentId; return; }
        submitting=true;
        location.href = event.target.value ? '/mistakes?id=' + encodeURIComponent(event.target.value) + '&step=2' : '/mistakes';
    });
    function countCharacters() {
        const total = ['instructions','rubric','answers'].reduce((sum,name) => sum + (document.querySelector('textarea[name="'+name+'"]').value.length),0);
        let counter = document.getElementById('character-budget');
        if (!counter) { counter = document.createElement('p'); counter.id = 'character-budget'; counter.className = 'char-budget'; document.querySelector('.assignment-picker').after(counter); }
        counter.textContent = total.toLocaleString() + ' / 12,000 typed characters across instructions, rubric and answers';
        counter.classList.toggle('over-limit', total > 12000);
        counter.hidden = active > 2;
        return total;
    }
    function updateSelection() {
        const form = document.getElementById('save-feedback');
        if (!form) return;
        const count = form.querySelectorAll('[name="item"]:checked').length;
        const label = form.querySelector('[data-selected-count]');
        if (label) label.textContent = count === 1 ? '1 item selected for practice' : count + ' items selected for practice';
        const button = form.querySelector('.practice-save-bar button:not([type="button"])');
        if (button) button.disabled = count === 0;
    }
    document.addEventListener('change', event => {
        if (event.target.matches?.('#save-feedback [name="item"]')) updateSelection();
    });
    document.addEventListener('input', countCharacters);
    document.addEventListener('change', async event => {
        const field = event.target;
        if (!(field instanceof HTMLInputElement) || !field.hasAttribute('data-import') || !field.files?.length) return;
        const target = document.getElementById('text-' + field.dataset.import);
        const status = document.getElementById('import-note-' + field.dataset.import);
        if (target.value.trim() && !window.confirm('Replace the current text with the contents of this file?')) { field.value = ''; return; }
        const file = field.files[0];
        if (file.size > 5 * 1024 * 1024) { status.textContent = 'Choose a file up to 5 MB.'; status.classList.add('import-error'); field.value=''; return; }
        if (importing) { status.textContent = 'Wait for the other file to finish loading.'; field.value=''; return; }
        importing = true;
        const buttons = [...section().querySelectorAll('button:not([type="button"]), input[type="file"]')];
        const disabled = buttons.map(button => button.disabled);
        buttons.forEach(button => { button.disabled = true; });
        status.textContent = 'Reading the file on this computer…'; status.classList.remove('import-error');
        try {
            const data = new FormData(); data.append('file',file);
            const response = await fetch('/mistakes/import',{method:'POST',body:data});
            const result = await response.json();
            if (!response.ok) throw new Error(result.error || 'The file could not be read.');
            target.value = result.text;
            const container=target.closest('[data-document-role]');
            const token=container.querySelector('[data-document-token]');
            const preview=container.querySelector('[data-pdf-preview]');
            if(result.document){
                token.value=result.document.token;target.required=false;preview.replaceChildren();preview.hidden=false;
                const title=document.createElement('p');const strong=document.createElement('strong');strong.textContent=result.document.name+' · '+result.document.pages+' page(s)';title.append(strong);preview.append(title);
                const help=document.createElement('p');help.className='window-help';help.textContent='All page images are included. Open a page to zoom in.';preview.append(help);
                const pages=document.createElement('div');pages.className='pdf-pages';
                for(let page=1;page<=result.document.pages;page++){
                    const link=document.createElement('a');link.href='/mistakes/page?document='+encodeURIComponent(result.document.token)+'&page='+page;link.target='_blank';link.rel='noopener';
                    const image=document.createElement('img');image.src=link.href;image.alt='PDF page '+page;image.loading='lazy';
                    const caption=document.createElement('span');caption.textContent='Page '+page;link.append(image,caption);pages.append(link);
                }
                preview.append(pages);
                const remove=document.createElement('button');remove.type='button';remove.className='quiet';remove.setAttribute('data-remove-document','');remove.textContent='Remove from assignment';preview.append(remove);
            }else{token.value='';target.required=container.dataset.documentRole!=='rubric';preview.replaceChildren();preview.hidden=true;}
            status.textContent = (result.document?'PDF attached. Review every page below before saving. ':'Text loaded. Review it below before saving. ') + (result.warning || '');
            countCharacters(); target.focus();
        } catch (error) {
            status.textContent = error.message || 'The upload could not finish. Your existing text is unchanged.';
            status.classList.add('import-error');
        } finally {
            importing = false; field.value = '';
            buttons.forEach((button,index) => { button.disabled = disabled[index]; });
        }
    });
    document.addEventListener('invalid', event => {
        event.target.closest('.feedback-group')?.setAttribute('open', '');
        event.target.closest('.recheck-settings')?.setAttribute('open', '');
    }, true);
    document.addEventListener('submit', event => {
        if (event.defaultPrevented) return;
        if (importing) { event.preventDefault(); notice('Wait for the file to finish loading before saving.',true); return; }
        if (event.target.matches('.mistake-draft') && countCharacters() > 12000) {
            event.preventDefault(); notice('The combined text is over the free-tier limit. Check a smaller section; nothing will be cut off.',true); return;
        }
        if (event.target.id === 'save-feedback' && !event.target.querySelector('[name="item"]:checked')) {
            event.preventDefault(); notice('Select at least one practice item to save.',true); return;
        }
        submitting = true;
        if (event.submitter) { const button=event.submitter;button.setAttribute('aria-busy','true');setTimeout(()=>{button.disabled=true;},0); }
    });
    window.addEventListener('beforeunload', event => {
        if (!submitting && (importing || dirty())) { event.preventDefault(); event.returnValue=''; }
    });
    window.addEventListener('pageshow', () => { submitting=false;document.querySelectorAll('button[aria-busy]').forEach(button=>{button.disabled=false;button.removeAttribute('aria-busy');}); });
    const messages = {
        assignment:'Assignment instructions saved. Add your answers next.',
        answers:'Answers saved. You can now request AI feedback.',
        mistakes:'Selected practice items saved. Try one below.',
        retry:'Your retry and self-assessment have been saved.'
    };
    const url = new URL(location.href);const saved=url.searchParams.get('saved');
    if (document.body.dataset.merror !== 'true' && Object.hasOwn(messages,saved)) notice(messages[saved]);
    if (url.searchParams.has('saved')) {url.searchParams.delete('saved');history.replaceState(null,'',url.pathname+url.search);}
    show(active,false);countCharacters();updateSelection();
    if (document.body.dataset.merror === 'true') section().querySelector('[role="alert"]')?.scrollIntoView({block:'center'});
    const pending = document.querySelector('[data-grading-id]');
    if (pending) {
        async function poll() {
            try {
                const response = await fetch('/mistakes/status?id='+encodeURIComponent(pending.dataset.gradingId),{cache:'no-store'});
                if (!response.ok) throw new Error();
                const data = await response.json();
                if (data.status !== 'GRADING') {
                    feedbackReady = true;
                    if (active === 3) location.href='/mistakes?id='+encodeURIComponent(assignmentId)+'&step=3';
                    else notice(data.status === 'FAILED' ? 'The AI review could not finish. Your work is saved; open Feedback for the reason.' : 'Your AI check has finished. Open Feedback to review the result.', data.status === 'FAILED');
                    return;
                }
                document.getElementById('grading-connection').textContent=data.progress || 'Checking your work…';
            } catch (_) {
                document.getElementById('grading-connection').textContent='Waiting for the server. Keep the Server tab running; your draft is saved.';
            }
            setTimeout(poll,2000);
        }
        setTimeout(poll,1500);
    }
})();
