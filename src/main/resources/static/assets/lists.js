'use strict';

{
    const main = document.getElementById('main');
    if (main) setupLists(main);
}

function setupLists(main) {
    const collator = new Intl.Collator('ko', { numeric: true, sensitivity: 'base' });
    const entries = [];
    const ignored = 'form, button, select, textarea, .actions, [hidden], [data-list-ignore]';
    const normalize = text => text.normalize('NFKC').toLocaleLowerCase('ko')
        .replace(/(?<=\d),(?=\d)/g, '').replace(/\s+/g, ' ').trim();

    function listText(element) {
        const walker = document.createTreeWalker(element, NodeFilter.SHOW_TEXT);
        const parts = [];
        while (walker.nextNode()) {
            const node = walker.currentNode;
            if (!node.parentElement.closest(ignored) && node.textContent.trim()) parts.push(node.textContent.trim());
        }
        return parts.join(' ');
    }

    function compare(left, right, direction) {
        const blank = value => value === '' || value === '—';
        if (blank(left) || blank(right)) return Number(blank(left)) - Number(blank(right));
        const numeric = /^[+-]?\d+(?:\.\d+)?$/;
        const amount = value => value.replace(/,/g, '').replace(/\s*(원|%)$/, '');
        const a = amount(left);
        const b = amount(right);
        const order = numeric.test(a) && numeric.test(b) ? Number(a) - Number(b) : collator.compare(left, right);
        return order * direction;
    }

    function sort(items, key, direction) {
        const ordered = items.map(item => ({ item, value: key(item) }));
        ordered.sort((a, b) => compare(a.value, b.value, direction));
        for (const { item } of ordered) item.parentElement.append(item);
    }

    function track(item, text) {
        entries.push({
            item,
            text: normalize(text),
            details: item.closest('details')
        });
    }

    for (const table of main.querySelectorAll('table:not([data-list-ignore])')) {
        const header = table.tHead?.rows[table.tHead.rows.length - 1];
        if (!header) continue;
        const columns = [...header.cells].filter(cell => cell.tagName === 'TH' && !cell.hasAttribute('data-list-ignore'));
        const groups = [...table.tBodies].map(body => [...body.rows].filter(row =>
            !row.hidden && !row.hasAttribute('data-list-ignore') && row.cells.length === header.cells.length));
        const values = new Map();
        for (const row of groups.flat()) {
            const texts = columns.map(cell => listText(row.cells[cell.cellIndex]));
            values.set(row, columns.map((cell, index) => row.cells[cell.cellIndex].dataset.listTitle ?? texts[index]));
            track(row, texts.join(' '));
        }
        if (table.hasAttribute('data-mobile-records')) prepareMobileRecords(table, header, groups.flat());

        let active = columns.find(cell => cell.hasAttribute('data-list-default'));
        active?.setAttribute('aria-sort', 'ascending');
        let direction = 1;
        for (const [index, cell] of columns.entries()) {
            const title = cell.textContent.trim();
            if (!title) continue;
            const button = document.createElement('button');
            button.type = 'button';
            button.className = 'list-sort';
            button.textContent = title;
            button.setAttribute('aria-label', title + ' 정렬');
            cell.replaceChildren(button);
            button.addEventListener('click', () => {
                direction = active === cell ? -direction : 1;
                active?.removeAttribute('aria-sort');
                active = cell;
                cell.setAttribute('aria-sort', direction === 1 ? 'ascending' : 'descending');
                for (const rows of groups) {
                    sort(rows, row => values.get(row)[index], direction);
                }
            });
        }
    }

    for (const list of main.querySelectorAll('.item-list, .payment-list, [data-list]')) {
        if (list.hasAttribute('data-list-ignore')) continue;
        const items = [...list.children].filter(item =>
            !item.hidden && item.matches('li, article, [data-list-item]') && !item.hasAttribute('data-list-ignore'));
        if (!items.length) continue;
        const titles = new Map(items.map(item => {
            const title = item.querySelector('h3, strong, a:not(.button), summary');
            return [item, item.dataset.listTitle ?? listText(title ?? item)];
        }));
        for (const item of items) track(item, [titles.get(item), item.dataset.listText ?? '', listText(item)].join(' '));

        const listHeading = list.parentElement.querySelector(':scope > h2, :scope > summary, :scope > .section-head > h2');
        const listName = listHeading?.textContent.trim() || '목록';
        const buttons = [];
        let active;
        let direction = 1;

        function updateButtons() {
            for (const { button, label } of buttons) {
                const selected = button === active;
                if (selected) button.dataset.direction = direction === 1 ? 'ascending' : 'descending';
                else delete button.dataset.direction;
                button.textContent = selected ? `${label} ${direction === 1 ? '오름차순' : '내림차순'}` : label;
                button.setAttribute('aria-label', `${listName} ${button.textContent} 정렬`);
            }
        }

        function addSortButton(label, key) {
            const button = document.createElement('button');
            button.type = 'button';
            button.className = 'list-sort list-title-sort';
            buttons.push({ button, label });
            button.addEventListener('click', () => {
                direction = active === button ? -direction : 1;
                active = button;
                sort(items, key, direction);
                updateButtons();
            });
            return button;
        }

        const titleButton = addSortButton('제목순', item => titles.get(item));
        if (list.hasAttribute('data-list-due-sort')) {
            const controls = document.createElement('div');
            controls.className = 'actions';
            controls.setAttribute('role', 'group');
            controls.setAttribute('aria-label', listName + ' 정렬 기준');
            controls.append(titleButton, addSortButton('납입일순', item => item.dataset.listDue));
            list.before(controls);
            active = titleButton;
        } else {
            list.before(titleButton);
        }
        updateButtons();
    }

    if (!main.hasAttribute('data-list-search') || !entries.length) return;

    const searchBar = document.createElement('div');
    searchBar.className = 'panel list-search';
    searchBar.setAttribute('role', 'search');
    const label = document.createElement('label');
    label.textContent = main.dataset.listSearch || '목록 검색';
    const search = document.createElement('input');
    search.type = 'search';
    search.placeholder = '검색어 입력';
    search.autocomplete = 'off';
    label.append(search);
    const status = document.createElement('p');
    status.className = 'muted';
    status.setAttribute('role', 'status');
    const scope = main.querySelector(':scope > [data-list-search-scope]');
    searchBar.append(label, status);
    if (scope) label.after(scope);
    const heading = main.querySelector(':scope > .page-heading');
    if (heading) heading.after(searchBar);
    else main.prepend(searchBar);

    const opened = new Set();
    search.addEventListener('input', () => {
        const query = normalize(search.value);
        const terms = query ? query.split(' ') : [];
        const matchingDetails = new Set();
        let count = 0;
        for (const { item, text, details } of entries) {
            const matches = terms.every(term => text.includes(term));
            item.hidden = !matches;
            if (matches) {
                count++;
                if (query && details) matchingDetails.add(details);
            }
        }
        for (const details of opened) {
            if (!matchingDetails.has(details)) {
                details.open = false;
                opened.delete(details);
            }
        }
        for (const details of matchingDetails) {
            if (!details.open) {
                details.open = true;
                opened.add(details);
            }
        }
        status.textContent = query ? (count ? `검색 결과 ${count.toLocaleString('ko-KR')}건` : '검색 결과가 없습니다.') : '';
    });
}

function prepareMobileRecords(table, header, rows) {
    table.classList.add('mobile-records');
    table.setAttribute('role', 'table');
    table.tHead.setAttribute('role', 'rowgroup');
    header.setAttribute('role', 'row');
    for (const column of header.cells) column.setAttribute('role', 'columnheader');
    for (const body of table.tBodies) body.setAttribute('role', 'rowgroup');

    for (const row of rows) {
        row.setAttribute('role', 'row');
        Array.from(row.cells).forEach((cell, index) => {
            cell.setAttribute('role', cell.matches('th') ? 'rowheader' : 'cell');
            if (index === 0 || header.cells[index].hasAttribute('data-list-ignore')) return;
            const label = document.createElement('span');
            label.className = 'mobile-record-label';
            label.setAttribute('aria-hidden', 'true');
            label.textContent = header.cells[index].textContent.trim();
            const value = document.createElement('span');
            value.className = 'mobile-record-value';
            value.append(...cell.childNodes);
            cell.classList.add('mobile-record-field');
            cell.append(label, value);
        });
    }
}
