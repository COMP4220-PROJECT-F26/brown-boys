(() => {
    const panels = [...document.querySelectorAll('.step-panel[data-step]')];
    if (panels.length !== 4) return;
    const selector = document.getElementById('topic-exam-selector');
    const topicCards = [...document.querySelectorAll('[data-topic-exam]')];
    let activeStep = 1;
    let submitting = false;

    // Browsers can block session storage. Navigation still works without it.
    const remember = (key, value) => {
        try { sessionStorage.setItem('studyPlanner.' + key, String(value)); } catch (_) {}
    };
    const recalled = key => {
        try { return sessionStorage.getItem('studyPlanner.' + key); } catch (_) { return null; }
    };
    function route(hash) {
        let value;
        try { value = decodeURIComponent(hash.replace(/^#/, '')); } catch (_) { return null; }
        const topic = value.match(/^topics-exam-(\d+)$/);
        if (topic) return {step: 2, exam: topic[1]};
        if (value === 'topics') return {step: 2};
        if (value === 'exams' || /^exam-\d+$/.test(value)) return {step: 1};
        if (value === 'availability' || /^availability-/.test(value)) return {step: 3};
        if (value === 'study-plan') return {step: 4};
        return null;
    }
    function selectExam(id) {
        if (!selector) return;
        if (![...selector.options].some(option => option.value === String(id))) {
            id = selector.options[0]?.value;
        }
        selector.value = String(id || '');
        topicCards.forEach(card => { card.hidden = card.dataset.topicExam !== selector.value; });
        remember('exam', selector.value);
    }
    function currentPanel() { return panels.find(panel => Number(panel.dataset.step) === activeStep); }
    function editableFields(form) {
        return [...form.elements].filter(field => field instanceof HTMLInputElement
            || field instanceof HTMLSelectElement || field instanceof HTMLTextAreaElement)
            .filter(field => !field.disabled && !['hidden', 'submit', 'button'].includes(field.type));
    }
    function initialValue(field) {
        if (field.hasAttribute('data-saved-value')) return field.dataset.savedValue;
        if (field instanceof HTMLSelectElement) {
            return [...field.options].find(option => option.defaultSelected)?.value || field.options[0]?.value || '';
        }
        return field.defaultValue;
    }
    function dirtyForms() {
        return [...currentPanel().querySelectorAll('form[data-draft], form[data-edit]')]
            .filter(form => !form.closest('[hidden]'))
            .filter(form => !form.hasAttribute('data-edit')
                || form.closest('[data-inline-editor]')?.dataset.editing === 'true')
            .filter(form => form.dataset.serverError === 'true'
                || editableFields(form).some(field => field.value !== initialValue(field)));
    }
    function warning(message) {
        const panel = currentPanel();
        let note = panel.querySelector('.wizard-warning');
        if (!note) {
            note = document.createElement('p');
            note.className = 'wizard-warning';
            note.setAttribute('role', 'alert');
            note.tabIndex = -1;
            panel.querySelector('.step-heading').after(note);
        }
        note.textContent = message;
        note.focus();
    }
    function leaveStep() {
        const forms = dirtyForms();
        if (!forms.length) return true;
        if (!window.confirm('You have unsaved changes. Leave this step and discard them?')) return false;
        forms.forEach(form => {
            const editor = form.closest('[data-inline-editor]');
            if (editor) editor.querySelector('[data-cancel-edit]')?.click();
            else {
                form.querySelector('[data-clear-form]')?.click();
                form.reset();
            }
        });
        return true;
    }
    function showStep(number, focus = true, updateHash = true) {
        if (![1, 2, 3, 4].includes(Number(number))) number = 1;
        activeStep = Number(number);
        if (focus) document.getElementById('save-message').hidden = true;
        panels.forEach(panel => { panel.hidden = Number(panel.dataset.step) !== activeStep; });
        document.querySelectorAll('[data-go-step]').forEach(link => {
            if (Number(link.dataset.goStep) === activeStep) link.setAttribute('aria-current', 'step');
            else link.removeAttribute('aria-current');
        });
        remember('step', activeStep);
        if (updateHash) {
            const hash = activeStep === 2 && selector ? 'topics-exam-' + selector.value : currentPanel().id;
            history.replaceState(null, '', location.pathname + location.search + '#' + hash);
        }
        if (focus) {
            currentPanel().querySelector('h2')?.focus({preventScroll: true});
            document.querySelector('.wizard-nav').scrollIntoView({block: 'start'});
        }
    }

    document.addEventListener('click', event => {
        if (!(event.target instanceof Element)) return;
        const clear = event.target.closest('[data-clear-form]');
        if (clear) {
            const form = clear.closest('form');
            editableFields(form).forEach(field => {
                const value = form.id === 'window-form' && field.name === 'date'
                    ? document.body.dataset.today : '';
                field.value = value;
                if (field instanceof HTMLSelectElement) {
                    [...field.options].forEach(option => { option.defaultSelected = option.value === value; });
                } else field.defaultValue = value;
            });
            form.dataset.serverError = 'false';
            form.parentElement.querySelector('[role="alert"]')?.remove();
            currentPanel().querySelector('.wizard-warning')?.remove();
            updateBudgetHelp();
            editableFields(form)[0]?.focus();
            return;
        }
        const addWindow = event.target.closest('[data-add-window]');
        if (addWindow) {
            const form = document.getElementById('window-form');
            if (dirtyForms().length) {
                warning('Save or clear your current entries before adding another window.');
                return;
            }
            form.elements.date.value = addWindow.dataset.addWindow;
            updateBudgetHelp();
            form.elements.start.focus();
            form.scrollIntoView({block: 'center'});
            return;
        }
        const button = event.target.closest('[data-next-step], [data-prev-step]');
        const link = event.target.closest('a[href^="#"]');
        const destination = link ? route(link.hash) : null;
        if (!button && !destination) return;
        event.preventDefault();
        const target = button ? Number(button.dataset.nextStep || button.dataset.prevStep) : destination.step;
        if (button?.hasAttribute('data-next-step')) {
            if (dirtyForms().length) {
                warning('Your entries aren’t saved yet. Use the save button in this step, then continue.');
                return;
            }
            if (activeStep === 1 && document.body.dataset.hasExams !== 'true') {
                warning('Save your first exam above before moving on to topics.');
                return;
            }
            const selected = topicCards.find(card => !card.hidden);
            if (activeStep === 2 && (!selected || Number(selected.dataset.topicCount) === 0)) {
                warning('Save at least one topic for this exam before choosing study time.');
                return;
            }
        } else if (!leaveStep()) return;
        currentPanel().querySelector('.wizard-warning')?.remove();
        if (destination?.exam) selectExam(destination.exam);
        showStep(target);
        if (link && /^#exam-/.test(link.hash)) document.querySelector(link.hash)?.scrollIntoView({block: 'center'});
    });

    selector?.addEventListener('change', () => {
        const next = selector.value;
        if (!leaveStep()) { selector.value = recalled('exam') || selector.options[0].value; return; }
        selectExam(next);
        showStep(2, false);
    });
    document.addEventListener('submit', event => {
        if (event.defaultPrevented) return;
        submitting = true;
        const button = event.submitter;
        if (button) {
            button.setAttribute('aria-busy', 'true');
            // Delay disabling until the browser has collected form data.
            setTimeout(() => { button.disabled = true; }, 0);
        }
    });
    window.addEventListener('beforeunload', event => {
        if (!submitting && dirtyForms().length) {
            event.preventDefault();
            event.returnValue = '';
        }
    });
    window.addEventListener('pageshow', () => {
        submitting = false;
        document.querySelectorAll('button[aria-busy]').forEach(button => {
            button.disabled = false;
            button.removeAttribute('aria-busy');
        });
    });
    window.addEventListener('hashchange', () => {
        const next = route(location.hash);
        if (!next) return;
        if (!leaveStep()) { showStep(activeStep, false); return; }
        if (next.exam) selectExam(next.exam);
        showStep(next.step, true, false);
    });

    const windowForm = document.getElementById('window-form');
    function updateBudgetHelp() {
        if (!windowForm) return;
        const help = document.getElementById('window-budget-help');
        const date = windowForm.elements.date.value;
        const savedDay = [...document.querySelectorAll('[data-study-date]')]
            .find(day => day.dataset.studyDate === date);
        if (savedDay) {
            help.textContent = `This day has a ${savedDay.dataset.dailyLimit}-minute limit. Leave blank to keep it, or enter a new daily limit.`;
        } else {
            const start = windowForm.elements.start.value.split(':').map(Number);
            const end = windowForm.elements.end.value.split(':').map(Number);
            const minutes = end[0] * 60 + end[1] - start[0] * 60 - start[1];
            help.textContent = Number.isFinite(minutes) && minutes > 0
                ? `This window is ${minutes} minutes. Leave blank to use up to ${minutes} minutes on this day, or enter a smaller limit.`
                : 'Leave blank to use this whole window as the daily limit for a new day. Use 0 for a day off.';
        }
    }
    windowForm?.addEventListener('input', updateBudgetHelp);
    updateBudgetHelp();

    const requested = route(location.hash);
    const errorStep = Number(document.body.dataset.initialStep);
    selectExam(errorStep === 2 ? document.body.dataset.errorExam : requested?.exam || recalled('exam'));
    document.body.classList.add('wizard-ready');
    showStep(errorStep || requested?.step || Number(recalled('step')) || 1,
        false, Boolean(errorStep) || !requested);
    const savedNotices = {
        exam: 'Exam saved. Add or review its topics, then continue.',
        'exam-deleted': 'Exam removed. Completed study history stays saved.',
        topic: 'Topic saved. Add another topic, or choose Next: study time.',
        'topic-deleted': 'Topic removed. You can update your plan after making changes.',
        time: 'Study time saved. Check the daily allowance below, then review your plan.',
        limit: 'Daily limit saved. Generate an updated plan to use it.',
        'time-removed': 'Free window removed. Update your plan to use the remaining hours.',
        completed: 'Session marked completed. Your progress and history are saved.',
        plan: 'Your plan is updated. Review the sessions and any work that still needs time.'
    };
    const currentUrl = new URL(location.href);
    const savedNotice = savedNotices[currentUrl.searchParams.get('saved')];
    if (!errorStep && savedNotice) {
        const message = document.getElementById('save-message');
        message.textContent = savedNotice;
        message.hidden = false;
    }
    if (currentUrl.searchParams.has('saved')) {
        currentUrl.searchParams.delete('saved');
        history.replaceState(null, '', currentUrl.pathname + currentUrl.search + currentUrl.hash);
    }
    if (errorStep) {
        const alert = currentPanel().querySelector('[role="alert"]');
        if (alert) {
            alert.tabIndex = -1;
            alert.focus();
        }
    }
})();
