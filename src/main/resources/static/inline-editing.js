(() => {
    function editorForm(editor) {
        return document.getElementById(editor.dataset.editForm);
    }

    function savedFields(editor) {
        return Array.from(editorForm(editor).elements)
            .filter(field => field.hasAttribute('data-saved-value'));
    }

    function cancelEditing(editor, focusButton = true) {
        for (const field of savedFields(editor)) {
            field.value = field.dataset.savedValue;
        }

        editor.querySelectorAll('[role="alert"]')
            .forEach(item => item.remove());

        editor.dataset.editing = 'false';

        const button = editor.querySelector('[data-start-edit]');
        button.setAttribute('aria-expanded', 'false');

        if (focusButton) button.focus();
    }

    document.addEventListener('click', event => {
        if (!(event.target instanceof Element)) return;

        const button = event.target.closest(
            '[data-start-edit], [data-cancel-edit]');

        if (!button) return;

        const editor = button.closest('[data-inline-editor]');
        if (!editor) return;

        if (button.hasAttribute('data-cancel-edit')) {
            cancelEditing(editor);
            return;
        }

        const active = document.querySelector(
            '[data-inline-editor][data-editing="true"]');

        if (active && active !== editor) {
            const changed = savedFields(active).some(
                field => field.value !== field.dataset.savedValue);

            if (changed &&
                !window.confirm('Discard the other unsaved changes?')) {
                return;
            }

            cancelEditing(active, false);
        }

        editor.dataset.editing = 'true';
        button.setAttribute('aria-expanded', 'true');

        const firstField = savedFields(editor)[0];
        if (firstField) firstField.focus();
    });
})();
