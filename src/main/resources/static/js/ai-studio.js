(() => {
    'use strict';
    const tabs = [...document.querySelectorAll('.studio-tabs [role=tab]')];
    if (!tabs.length) return;

    // Tabs: arrow keys move between them, and /ai#roadmap opens a tool directly.
    const select = (tab, focus) => {
        tabs.forEach(t => {
            const on = t === tab;
            t.setAttribute('aria-selected', String(on));
            t.tabIndex = on ? 0 : -1;
            document.getElementById(t.getAttribute('aria-controls')).hidden = !on;
        });
        if (focus) tab.focus();
        history.replaceState(null, '', '#' + tab.getAttribute('aria-controls').replace('panel-', ''));
    };
    tabs.forEach((tab, i) => {
        tab.addEventListener('click', () => select(tab, false));
        tab.addEventListener('keydown', event => {
            const next = { ArrowRight: i + 1, ArrowLeft: i - 1, Home: 0, End: tabs.length - 1 }[event.key];
            if (next === undefined) return;
            event.preventDefault();
            select(tabs[(next + tabs.length) % tabs.length], true);
        });
    });
    const linked = tabs.find(t => t.getAttribute('aria-controls') === 'panel-' + location.hash.slice(1));
    if (linked) select(linked, false);

    const el = (tag, className, text) => {
        const node = document.createElement(tag);
        if (className) node.className = className;
        if (text !== undefined && text !== null) node.textContent = text;
        return node;
    };

    /** Posts a form's JSON and hands back the parsed body, or shows the error in its status line. */
    const submit = (form, status, busyText, body, render) => form.addEventListener('submit', async event => {
        event.preventDefault();
        if (!form.reportValidity()) return;
        const button = form.querySelector('[type=submit]');
        const controller = new AbortController();
        const timeout = setTimeout(() => controller.abort(), 45000);
        button.disabled = true;
        form.setAttribute('aria-busy', 'true');
        status.textContent = busyText;
        try {
            const response = await fetch(form.action, {
                method: 'POST', credentials: 'same-origin', signal: controller.signal,
                headers: { 'Content-Type': 'application/json', 'X-Requested-With': 'HotDevJobs' },
                body: JSON.stringify(body())
            });
            if (response.redirected || !response.headers.get('content-type')?.includes('application/json'))
                throw new Error('Your session may have expired. Refresh the page and sign in again.');
            const data = await response.json();
            if (!response.ok) throw new Error(data.message || 'This tool is unavailable right now.');
            status.textContent = render(data);
        } catch (error) {
            status.textContent = error.name === 'AbortError' ? 'This is taking longer than expected. Please try again shortly.' : error.message;
        } finally {
            clearTimeout(timeout);
            button.disabled = false;
            form.removeAttribute('aria-busy');
        }
    });
    const modes = { 'Remote-Only': 'Remote', 'Partial-Remote': 'Hybrid', 'Office-Only': 'On-site' };
    const value = (form, name) => form.elements[name]?.value.trim() || null;
    const number = (form, name) => { const v = value(form, name); return v === null ? null : Number(v); };

    const roadmapForm = document.querySelector('#roadmap-form');
    if (roadmapForm) {
        const result = document.querySelector('#roadmap-result');
        submit(roadmapForm, document.querySelector('#roadmap-status'), 'Mapping out your next few weeks…', () => ({
            goal: value(roadmapForm, 'goal'),
            hoursPerWeek: number(roadmapForm, 'hoursPerWeek'),
            weeks: number(roadmapForm, 'weeks'),
            consent: roadmapForm.elements.consent.checked
        }), data => {
            result.replaceChildren();
            const pace = el('div', 'roadmap-pace');
            pace.append(el('span', null, data.goal), el('span', null, `${data.hoursPerWeek} hours a week`), el('span', null, `${data.weeks} weeks`));
            result.append(pace);
            if (data.summary) result.append(el('p', 'roadmap-summary', data.summary));
            if (data.strengths.length) {
                const strengths = el('p', 'roadmap-strengths');
                strengths.append(el('b', null, 'Builds on'), ...data.strengths.map(s => el('span', 'chip', s)));
                result.append(strengths);
            }
            const phases = el('ol', 'roadmap-phases');
            data.phases.forEach((phase, i) => {
                const item = el('li', 'roadmap-phase');
                item.append(el('span', 'roadmap-phase-number', String(i + 1)));
                if (phase.weeks) item.append(el('p', 'roadmap-weeks', `Weeks ${phase.weeks}`));
                item.append(el('h4', null, phase.title));
                if (phase.focus) item.append(el('p', null, phase.focus));
                if (phase.steps.length) {
                    const steps = el('ul');
                    phase.steps.forEach(step => steps.append(el('li', null, step)));
                    item.append(steps);
                }
                if (phase.outcome) item.append(el('p', 'roadmap-outcome', `By the end: ${phase.outcome}`));
                phases.append(item);
            });
            result.append(phases);
            if (data.tip) result.append(el('p', 'roadmap-tip', data.tip));
            result.hidden = false;
            return 'Your roadmap is ready. Phases build on each other, so start at the top.';
        });
    }

    const talentForm = document.querySelector('#talent-form');
    if (talentForm) {
        const list = document.querySelector('#talent-results');
        const role = talentForm.elements.role;
        const job = talentForm.elements.jobId;
        job.addEventListener('change', () => {
            if (!role.value.trim() && job.value) role.value = job.selectedOptions[0].textContent.trim();
        });
        submit(talentForm, document.querySelector('#talent-status'), 'Reviewing your applicants…', () => ({
            jobId: number(talentForm, 'jobId'),
            role: value(talentForm, 'role'),
            skills: value(talentForm, 'skills'),
            minExperience: number(talentForm, 'minExperience'),
            maxExperience: number(talentForm, 'maxExperience'),
            maxPay: number(talentForm, 'maxPay'),
            currency: value(talentForm, 'currency'),
            employmentType: value(talentForm, 'employmentType'),
            workMode: value(talentForm, 'workMode'),
            location: value(talentForm, 'location'),
            maxNoticeDays: number(talentForm, 'maxNoticeDays'),
            notes: value(talentForm, 'notes'),
            consent: talentForm.elements.consent.checked
        }), data => {
            list.replaceChildren();
            data.candidates.forEach(c => {
                const item = el('li', 'ai-pick talent-pick');
                const link = el('a', null, c.name);
                link.href = talentForm.dataset.profileUrl + c.candidateId;
                const name = el('h4');
                name.append(link);
                const notice = c.noticePeriodDays === null ? null : c.noticePeriodDays === 0 ? 'Can join now' : `${c.noticePeriodDays} days' notice`;
                const meta = [c.headline || c.desiredRole, c.experience, c.location, modes[c.workMode] || c.workMode, c.expectedPay && `Expects ${c.expectedPay}`, notice]
                    .filter(Boolean).join(' · ');
                const skills = el('div', 'talent-skills');
                c.skills.forEach(s => skills.append(el('span', null, s)));
                item.append(name, el('p', 'talent-applied', c.appliedTo.length ? `Applied to ${c.appliedTo.join(', ')}` : ''),
                    el('p', 'ai-pick-meta', meta), skills, el('p', 'ai-pick-reason', c.reason),
                    el('span', 'ai-pick-quote', `From their profile: “${c.quote}”`));
                list.append(item);
            });
            list.hidden = !data.candidates.length;
            const found = data.candidates.length
                ? `Suggested ${data.candidates.length} of ${data.considered} applicants who meet your limits.`
                : data.considered ? `No strong fit among ${data.considered} applicants who meet your limits.` : '';
            const outside = data.filteredOut ? `${data.filteredOut} applicant(s) were outside your pay, experience, location or notice limits.` : '';
            const dropped = data.dropped ? `${data.dropped} suggestion(s) were removed because they failed the checks.` : '';
            return [found, data.note, outside, dropped].filter(Boolean).join(' ');
        });
    }
})();
