// StreamFolio site scripts: navbar state, mobile drawer, sticky install bar, theme switch.

document.addEventListener('DOMContentLoaded', () => {
    // Navbar border state
    const navbar = document.getElementById('navbar');

    // Mobile drawer
    const hamburgerBtn = document.getElementById('hamburger-btn');
    const drawerCloseBtn = document.getElementById('drawer-close-btn');
    const mobileDrawer = document.getElementById('mobile-drawer');

    function openDrawer() {
        if (!mobileDrawer) return;
        mobileDrawer.classList.add('active');
        document.body.style.overflow = 'hidden';
        if (hamburgerBtn) hamburgerBtn.setAttribute('aria-expanded', 'true');
        if (drawerCloseBtn) drawerCloseBtn.focus();
    }

    function closeDrawer() {
        if (!mobileDrawer) return;
        mobileDrawer.classList.remove('active');
        document.body.style.overflow = '';
        if (hamburgerBtn) {
            hamburgerBtn.setAttribute('aria-expanded', 'false');
            hamburgerBtn.focus();
        }
    }

    if (hamburgerBtn) hamburgerBtn.addEventListener('click', openDrawer);
    if (drawerCloseBtn) drawerCloseBtn.addEventListener('click', closeDrawer);

    if (mobileDrawer) {
        mobileDrawer.addEventListener('click', (e) => {
            if (e.target === mobileDrawer) closeDrawer();
        });
        mobileDrawer.querySelectorAll('.drawer-link').forEach(link => {
            link.addEventListener('click', () => {
                mobileDrawer.classList.remove('active');
                document.body.style.overflow = '';
                if (hamburgerBtn) hamburgerBtn.setAttribute('aria-expanded', 'false');
            });
        });
        document.addEventListener('keydown', (e) => {
            if (!mobileDrawer.classList.contains('active')) return;
            if (e.key === 'Escape') {
                closeDrawer();
            } else if (e.key === 'Tab') {
                // Keep focus inside the open drawer
                const focusable = mobileDrawer.querySelectorAll('a[href], button');
                const first = focusable[0];
                const last = focusable[focusable.length - 1];
                if (e.shiftKey && document.activeElement === first) {
                    e.preventDefault();
                    last.focus();
                } else if (!e.shiftKey && document.activeElement === last) {
                    e.preventDefault();
                    first.focus();
                }
            }
        });
    }

    // Sticky install bar on phones: appears once the hero actions have scrolled away
    const mobileStickyBar = document.getElementById('mobile-sticky-bar');
    const heroActions = document.querySelector('.hero-actions');
    if (mobileStickyBar && heroActions) {
        const update = () => {
            const gone = heroActions.getBoundingClientRect().bottom < 0;
            mobileStickyBar.classList.toggle('visible', gone && window.innerWidth <= 768);
        };
        window.addEventListener('scroll', update, { passive: true });
        window.addEventListener('resize', update);
        update();
    }

    // Logo scrolls to top on the home page
    const logoLink = document.getElementById('logo-link');
    if (logoLink) {
        logoLink.addEventListener('click', (e) => {
            e.preventDefault();
            window.scrollTo({ top: 0 });
        });
    }

    // Theme: URL param, then saved choice, then the OS setting
    const themeToggleBtns = document.querySelectorAll('.theme-toggle-btn');
    const urlTheme = new URLSearchParams(window.location.search).get('theme');
    let stored = null;
    try { stored = localStorage.getItem('streamfolio_landing_theme'); } catch (err) {}
    const osLight = window.matchMedia && window.matchMedia('(prefers-color-scheme: light)').matches;
    const initialTheme = urlTheme || stored || (osLight ? 'light' : 'dark');

    const sunSvg = '<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="5"></circle><line x1="12" y1="1" x2="12" y2="3"></line><line x1="12" y1="21" x2="12" y2="23"></line><line x1="4.22" y1="4.22" x2="5.64" y2="5.64"></line><line x1="18.36" y1="18.36" x2="19.78" y2="19.78"></line><line x1="1" y1="12" x2="3" y2="12"></line><line x1="21" y1="12" x2="23" y2="12"></line><line x1="4.22" y1="19.78" x2="5.64" y2="18.36"></line><line x1="18.36" y1="5.64" x2="19.78" y2="4.22"></line></svg>';
    const moonSvg = '<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z"></path></svg>';

    // Carry the chosen theme across pages when opened from file:// or without storage
    function updatePageLinks(theme) {
        document.querySelectorAll('a[href$=".html"]').forEach(link => {
            try {
                const url = new URL(link.href, window.location.href);
                if (theme === 'light') url.searchParams.set('theme', 'light');
                else url.searchParams.delete('theme');
                link.href = url.pathname + url.search + url.hash;
            } catch (err) {}
        });
    }

    function applyTheme(theme) {
        const light = theme === 'light';
        if (light) document.documentElement.setAttribute('data-theme', 'light');
        else document.documentElement.removeAttribute('data-theme');
        themeToggleBtns.forEach(btn => {
            const label = light ? 'Switch to dark theme' : 'Switch to light theme';
            btn.setAttribute('aria-label', label);
            btn.title = label;
            if (!btn.classList.contains('drawer-theme-btn')) btn.innerHTML = light ? moonSvg : sunSvg;
        });
        updatePageLinks(theme);
    }

    applyTheme(initialTheme);

    themeToggleBtns.forEach(btn => {
        btn.addEventListener('click', () => {
            const next = document.documentElement.getAttribute('data-theme') === 'light' ? 'dark' : 'light';
            try { localStorage.setItem('streamfolio_landing_theme', next); } catch (err) {}
            applyTheme(next);
        });
    });
});
