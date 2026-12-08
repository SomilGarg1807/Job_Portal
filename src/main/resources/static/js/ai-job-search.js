(() => {
    'use strict';
    const open = document.querySelector('#ai-search-open');
    const panel = document.querySelector('#ai-search');
    const form = document.querySelector('#ai-search-form');
    if (!panel || !form) return;
    const wish = form.querySelector('[name=wish]');
    const status = document.querySelector('#ai-search-status');
    const list = document.querySelector('#ai-search-results');

    // The dashboard opens the panel from the search bar; the AI studio shows it from the start.
    open?.addEventListener('click', () => {
        const show = panel.hidden;
        panel.hidden = !show;
        open.setAttribute('aria-expanded', String(show));
        if (!show) return;
        // Carry over whatever is already typed in the search bar.
        if (!wish.value.trim()) {
            const job = document.querySelector('#search-form [name=job]')?.value.trim();
            const where = document.querySelector('#search-form [name=location]')?.value.trim();
            wish.value = [job, where && `in ${where}`].filter(Boolean).join(' ');
        }
        panel.scrollIntoView({ block: 'nearest', behavior: 'smooth' });
        wish.focus();
    });

    const text = (tag, className, value) => {
        const element = document.createElement(tag);
        element.className = className;
        element.textContent = value;
        return element;
    };
    const modes = { 'Remote-Only': 'Remote', 'Partial-Remote': 'Hybrid', 'Office-Only': 'On-site' };
    const card = job => {
        const link = document.createElement('a');
        link.href = form.dataset.jobUrl + job.jobId;
        link.textContent = job.title;
        const title = document.createElement('h4');
        title.append(link);
        const meta = [job.company, job.location, modes[job.workMode] || job.workMode, job.jobType, job.experience].filter(Boolean).join(' · ');
        const item = document.createElement('li');
        item.className = 'ai-pick';
        item.append(title, text('p', 'ai-pick-meta', meta), text('p', 'ai-pick-reason', job.reason),
            text('span', 'ai-pick-quote', `From the job: “${job.jobQuote}”`));
        return item;
    };
    const summary = data => {
        const source = data.resumeUsed ? 'your profile and resume' : 'your profile';
        const found = data.jobs.length
            ? `Picked ${data.jobs.length} of ${data.considered} open jobs using ${source}.`
            : data.considered ? `No good matches among ${data.considered} open jobs.` : '';
        const dropped = data.dropped ? `${data.dropped} pick(s) were removed because they failed the checks.` : '';
        return [found, data.note, dropped].filter(Boolean).join(' ');
    };

    form.addEventListener('submit', async event => {
        event.preventDefault();
        if (!form.reportValidity()) return;
        const button = form.querySelector('[type=submit]');
        const controller = new AbortController();
        const timeout = setTimeout(() => controller.abort(), 45000);
        button.disabled = true;
        form.setAttribute('aria-busy', 'true');
        list.hidden = true;
        list.replaceChildren();
        status.textContent = 'Reading your profile and the open jobs…';
        try {
            const response = await fetch(form.action, {
                method: 'POST', credentials: 'same-origin', signal: controller.signal,
                headers: { 'Content-Type': 'application/json', 'X-Requested-With': 'HotDevJobs' },
                body: JSON.stringify({
                    wish: wish.value.trim(),
                    includeResume: form.querySelector('[name=includeResume]')?.checked ?? false,
                    consent: form.querySelector('[name=consent]').checked
                })
            });
            if (response.redirected || !response.headers.get('content-type')?.includes('application/json'))
                throw new Error('Your session may have expired. Refresh the page and sign in again.');
            const data = await response.json();
            if (!response.ok) throw new Error(data.message || 'AI search is unavailable right now.');
            data.jobs.forEach(job => list.append(card(job)));
            list.hidden = !data.jobs.length;
            status.textContent = summary(data);
        } catch (error) {
            status.textContent = error.name === 'AbortError' ? 'This is taking longer than expected. Please try again shortly.' : error.message;
        } finally {
            clearTimeout(timeout);
            button.disabled = false;
            form.removeAttribute('aria-busy');
        }
    });
})();
