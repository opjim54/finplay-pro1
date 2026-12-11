/* FynPlay Pro website — interactions (no dependencies). */
(function () {
  'use strict';
  var $ = function (s, r) { return (r || document).querySelector(s); };
  var $$ = function (s, r) { return Array.prototype.slice.call((r || document).querySelectorAll(s)); };
  var BN = window.FP_BN || {}, GAMES = window.FP_GAMES || [], MODES = window.FP_MODES || {}, CATS = window.FP_CATS || {};
  var EN = {}, ENH = {};
  var lang = 'en';

  // ------------------------------------------------------------ language
  $$('[data-i18n]').forEach(function (n) { EN[n.getAttribute('data-i18n')] = n.textContent; });
  $$('[data-i18n-html]').forEach(function (n) { ENH[n.getAttribute('data-i18n-html')] = n.innerHTML; });
  function setLang(l, save) {
    lang = l === 'bn' ? 'bn' : 'en';
    document.documentElement.lang = lang;
    $$('[data-i18n]').forEach(function (n) {
      var k = n.getAttribute('data-i18n');
      n.textContent = lang === 'bn' && BN[k] ? BN[k] : EN[k];
    });
    $$('[data-i18n-html]').forEach(function (n) {
      var k = n.getAttribute('data-i18n-html');
      n.innerHTML = lang === 'bn' && BN[k] ? BN[k] : ENH[k];
    });
    if (save) { try { localStorage.setItem('fp_lang', lang); } catch (e) { } }
    renderSpot(currentSpot);
    renderReviews();
  }
  function pickInitialLang() {
    var q = new URLSearchParams(location.search).get('lang');
    if (q) return q;
    try { var s = localStorage.getItem('fp_lang'); if (s) return s; } catch (e) { }
    return (navigator.language || '').toLowerCase().indexOf('bn') === 0 ? 'bn' : 'en';
  }
  function on(sel, ev, fn) { var n = $(sel); if (n) n.addEventListener(ev, fn); }
  on('#lang-toggle', 'click', function () { setLang(lang === 'en' ? 'bn' : 'en', true); });

  // ------------------------------------------------------------ nav
  var nav = $('#nav'), burger = $('#burger'), links = $('#nav-links');
  function onScroll() {
    nav.classList.toggle('scrolled', window.scrollY > 10);
    var fab = $('.fab-dl'); if (fab) fab.classList.toggle('show', window.scrollY > 700);
  }
  window.addEventListener('scroll', onScroll, { passive: true }); onScroll();
  function closeMenu() { links.classList.remove('open'); nav.classList.remove('menu-open'); burger.setAttribute('aria-expanded', 'false'); }
  burger.addEventListener('click', function () {
    var open = !links.classList.contains('open');
    links.classList.toggle('open', open); nav.classList.toggle('menu-open', open); burger.setAttribute('aria-expanded', String(open));
  });
  $$('#nav-links a').forEach(function (a) { a.addEventListener('click', closeMenu); });
  // active section highlight
  var sections = ['games', 'inside', 'arena', 'features', 'download', 'faq'].map(function (id) { return document.getElementById(id); }).filter(Boolean);
  if ('IntersectionObserver' in window) {
    var so = new IntersectionObserver(function (es) {
      es.forEach(function (e) {
        if (!e.isIntersecting) return;
        $$('#nav-links a').forEach(function (a) { a.classList.toggle('active', a.getAttribute('href') === '#' + e.target.id); });
      });
    }, { rootMargin: '-45% 0px -50% 0px' });
    sections.forEach(function (s) { so.observe(s); });
  }

  // ------------------------------------------------------------ reveal + counters
  if ('IntersectionObserver' in window) {
    var ro = new IntersectionObserver(function (es) {
      es.forEach(function (e) { if (e.isIntersecting) { e.target.classList.add('in'); ro.unobserve(e.target); } });
    }, { rootMargin: '0px 0px -8% 0px' });
    $$('.reveal').forEach(function (n) { ro.observe(n); });
    var co = new IntersectionObserver(function (es) {
      es.forEach(function (e) {
        if (!e.isIntersecting) return;
        co.unobserve(e.target);
        var el = e.target, end = +el.getAttribute('data-count'), suf = el.getAttribute('data-suffix') || '', t0 = performance.now();
        (function tick(t) {
          var p = Math.min(1, (t - t0) / 1200), v = Math.round(end * (1 - Math.pow(1 - p, 3)));
          el.textContent = v + suf; if (p < 1) requestAnimationFrame(tick);
        })(t0);
      });
    });
    $$('[data-count]').forEach(function (n) { co.observe(n); });
  } else $$('.reveal').forEach(function (n) { n.classList.add('in'); });

  // ------------------------------------------------------------ hero slides
  var slides = $$('#hero-slides figure'), si = 0;
  if (slides.length > 1) setInterval(function () {
    slides[si].classList.remove('on'); si = (si + 1) % slides.length; slides[si].classList.add('on');
  }, 3200);

  // ------------------------------------------------------------ filters
  $$('.filters .chip').forEach(function (c) {
    c.addEventListener('click', function () {
      var f = c.getAttribute('data-filter');
      $$('.filters .chip').forEach(function (x) { var on = x === c; x.classList.toggle('on', on); x.setAttribute('aria-pressed', String(on)); });
      $$('.game-card').forEach(function (card) { card.classList.toggle('hide', f !== 'all' && card.getAttribute('data-cat') !== f); });
    });
  });

  // ------------------------------------------------------------ helpers
  function g(id) { for (var i = 0; i < GAMES.length; i++) if (GAMES[i].id === id) return GAMES[i]; return null; }
  function L(obj, k) { return lang === 'bn' && obj[k + '_bn'] ? obj[k + '_bn'] : obj[k]; }
  function fill(list, items) {
    list.innerHTML = '';
    items.forEach(function (t) { var li = document.createElement('li'); li.textContent = t; list.appendChild(li); });
  }
  function modeItems(game) {
    return game.modes.map(function (m) { var d = MODES[m] || { en: m, bn: m, ic: '' }; return d.ic + ' ' + (lang === 'bn' ? d.bn : d.en); });
  }

  // ------------------------------------------------------------ spotlight
  var currentSpot = 'badminton';
  function renderSpot(id) {
    var game = g(id); if (!game) return;
    currentSpot = id;
    var img = $('#spot-img'); if (!img) return;
    if (img.getAttribute('data-id') !== id) {
      img.style.opacity = 0;
      setTimeout(function () { img.src = 'assets/games/' + id + '.webp'; img.alt = game.title + ' gameplay'; img.setAttribute('data-id', id); img.onload = function () { img.style.opacity = 1; }; }, 150);
    }
    $('#spot-title').textContent = L(game, 'title');
    $('#spot-sub').textContent = L(game, 'sub');
    $('#spot-players').textContent = L(game, 'players');
    fill($('#spot-pts'), lang === 'bn' ? game.pts_bn : game.pts);
    var sm = $('#spot-modes'); sm.innerHTML = '';
    modeItems(game).forEach(function (t) { var s = document.createElement('span'); s.className = 'chip-mini'; s.textContent = t; sm.appendChild(s); });
    $$('.spot-tab').forEach(function (b) { var on = b.getAttribute('data-spot') === id; b.classList.toggle('on', on); b.setAttribute('aria-selected', String(on)); });
  }
  $$('.spot-tab').forEach(function (b) { b.addEventListener('click', function () { renderSpot(b.getAttribute('data-spot')); }); });

  // ------------------------------------------------------------ game modal
  var modal = $('#game-modal'), openId = null, lastFocus = null;
  function visibleIds() { return $$('.game-card:not(.hide)').map(function (c) { return c.getAttribute('data-game'); }); }
  function openGame(id) {
    var game = g(id); if (!game) return;
    openId = id;
    $('#gm-img').src = 'assets/games/' + id + '.webp';
    $('#gm-img').alt = game.title + ' gameplay screenshot';
    $('#gm-title').textContent = L(game, 'title');
    $('#gm-sub').textContent = L(game, 'sub');
    $('#gm-players').textContent = L(game, 'players');
    var c = CATS[game.cat]; $('#gm-cat').textContent = c ? (lang === 'bn' ? c.bn : c.en) : '';
    fill($('#gm-pts'), lang === 'bn' ? game.pts_bn : game.pts);
    fill($('#gm-modes'), modeItems(game));
    if (modal.hidden) { lastFocus = document.activeElement; modal.hidden = false; document.body.style.overflow = 'hidden'; $('.modal-x').focus(); }
  }
  function closeGame() { modal.hidden = true; document.body.style.overflow = ''; openId = null; if (lastFocus) lastFocus.focus(); }
  function step(d) { var ids = visibleIds(), i = ids.indexOf(openId); if (i < 0) return; openGame(ids[(i + d + ids.length) % ids.length]); }
  $$('.game-card').forEach(function (card) {
    card.addEventListener('click', function (e) { if (e.target.closest && e.target.closest('a')) return; openGame(card.getAttribute('data-game')); });
    card.addEventListener('keydown', function (e) { if (e.target !== card) return; if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); openGame(card.getAttribute('data-game')); } });
  });
  if (modal) $$('[data-close]', modal).forEach(function (n) { n.addEventListener('click', closeGame); });
  on('#gm-prev', 'click', function () { step(-1); });
  on('#gm-next', 'click', function () { step(1); });
  document.addEventListener('keydown', function (e) {
    if (!modal || modal.hidden) return;
    if (e.key === 'Escape') closeGame();
    if (e.key === 'ArrowRight') step(1);
    if (e.key === 'ArrowLeft') step(-1);
    if (e.key === 'Tab') { // keep focus inside the dialog
      var f = $$('button, a[href]', modal).filter(function (n) { return n.offsetParent !== null; });
      if (!f.length) return;
      if (e.shiftKey && document.activeElement === f[0]) { e.preventDefault(); f[f.length - 1].focus(); }
      else if (!e.shiftKey && document.activeElement === f[f.length - 1]) { e.preventDefault(); f[0].focus(); }
    }
  });

  // ------------------------------------------------------------ payout preview
  function money(n) { return '৳' + n.toLocaleString('en-US'); }
  $$('.sim-tiers button').forEach(function (b) {
    b.addEventListener('click', function () {
      $$('.sim-tiers button').forEach(function (x) { x.classList.toggle('on', x === b); x.setAttribute('aria-checked', String(x === b)); });
      var fee = +b.getAttribute('data-fee');
      $('#sim-win').textContent = money(Math.round(fee * 2 * 0.9));
      $('#sim-lose').textContent = money(fee);
    });
  });

  // ------------------------------------------------------------ copy + toast
  function toast(msg) {
    var t = $('#toast'); t.textContent = msg; t.classList.add('show');
    clearTimeout(toast._t); toast._t = setTimeout(function () { t.classList.remove('show'); }, 2200);
  }
  function copy(text, okMsg) {
    var done = function () { toast(okMsg); };
    if (navigator.clipboard && window.isSecureContext) navigator.clipboard.writeText(text).then(done, fallback); else fallback();
    function fallback() {
      var ta = document.createElement('textarea'); ta.value = text; ta.style.position = 'fixed'; ta.style.opacity = '0';
      document.body.appendChild(ta); ta.select();
      try { document.execCommand('copy'); done(); } catch (e) { toast(text); }
      document.body.removeChild(ta);
    }
  }
  on('#copy-apk', 'click', function () { copy($('#apk-link').textContent, lang === 'bn' ? 'APK লিংক কপি হয়েছে' : 'APK link copied'); });
  on('#copy-tg', 'click', function () { copy('@jim151', lang === 'bn' ? 'টেলিগ্রাম আইডি কপি হয়েছে' : 'Telegram ID copied'); });
  $$('a[download]').forEach(function (a) {
    a.addEventListener('click', function () { toast(lang === 'bn' ? 'ডাউনলোড শুরু হচ্ছে…' : 'Starting download…'); });
  });

  // ------------------------------------------------------------ highlights slider
  var track = $('#hl-track');
  if (track) {
    var hs = $$('.hl-slide', track), dots = $$('.hl-dot'), hi = 0, timer = null, paused = false;
    var reduce = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    function goHl(i, smooth) {
      hi = (i + hs.length) % hs.length;
      track.scrollTo({ left: hs[hi].offsetLeft - track.offsetLeft, behavior: smooth === false || reduce ? 'auto' : 'smooth' });
      mark();
    }
    function mark() {
      dots.forEach(function (d, k) { d.classList.toggle('on', k === hi); d.setAttribute('aria-current', k === hi ? 'true' : 'false'); });
      hs.forEach(function (sl, k) { sl.classList.toggle('on', k === hi); });
    }
    var st;
    track.addEventListener('scroll', function () {
      clearTimeout(st);
      st = setTimeout(function () {
        var x = track.scrollLeft, best = 0, bd = 1e9;
        hs.forEach(function (sl, k) { var d = Math.abs(sl.offsetLeft - track.offsetLeft - x); if (d < bd) { bd = d; best = k; } });
        hi = best; mark();
      }, 80);
    }, { passive: true });
    on('#hl-prev', 'click', function () { goHl(hi - 1); });
    on('#hl-next', 'click', function () { goHl(hi + 1); });
    dots.forEach(function (d) { d.addEventListener('click', function () { goHl(+d.getAttribute('data-i')); }); });
    track.setAttribute('tabindex', '0');
    track.addEventListener('keydown', function (e) {
      if (e.key === 'ArrowRight') { e.preventDefault(); goHl(hi + 1); }
      if (e.key === 'ArrowLeft') { e.preventDefault(); goHl(hi - 1); }
    });
    var box = track.parentNode;
    ['mouseenter', 'focusin', 'touchstart'].forEach(function (ev) { box.addEventListener(ev, function () { paused = true; }, { passive: true }); });
    ['mouseleave', 'focusout'].forEach(function (ev) { box.addEventListener(ev, function () { paused = false; }); });
    if (!reduce) timer = setInterval(function () {
      if (paused || document.hidden) return;
      var r = track.getBoundingClientRect(); if (r.bottom < 0 || r.top > innerHeight) return;
      goHl(hi + 1);
    }, 5000);
    mark();
  }

  // ------------------------------------------------------------ real reviews (window.FP_REVIEWS)
  function renderReviews() {
    var rt = $('#rv-track'), empty = $('#rv-empty'); if (!rt) return;
    var list = (window.FP_REVIEWS || []).filter(function (r) { return r && r.name && (r.text || r.text_bn); });
    rt.innerHTML = '';
    if (empty) empty.hidden = list.length > 0;
    rt.hidden = list.length === 0;
    list.forEach(function (r) {
      var li = document.createElement('li'); li.className = 'rv-card';
      var stars = document.createElement('div'); stars.className = 'rv-stars';
      var n = Math.max(0, Math.min(5, Math.round(r.rating || 5)));
      stars.textContent = '★★★★★'.slice(0, n) + '☆☆☆☆☆'.slice(0, 5 - n);
      stars.setAttribute('aria-label', n + ' / 5');
      var q = document.createElement('blockquote'); q.textContent = lang === 'bn' && r.text_bn ? r.text_bn : (r.text || r.text_bn);
      var who = document.createElement('div'); who.className = 'rv-who';
      if (r.photo) { var im = document.createElement('img'); im.src = r.photo; im.alt = ''; im.width = 44; im.height = 44; im.loading = 'lazy'; who.appendChild(im); }
      else { var av = document.createElement('span'); av.className = 'rv-av'; av.textContent = r.name.trim().charAt(0).toUpperCase(); who.appendChild(av); }
      var nm = document.createElement('span'); nm.innerHTML = '<b></b><small></small>';
      nm.firstChild.textContent = r.name; nm.lastChild.textContent = r.date || '';
      who.appendChild(nm);
      li.appendChild(stars); li.appendChild(q); li.appendChild(who); rt.appendChild(li);
    });
  }

  var y = $('#year'); if (y) y.textContent = new Date().getFullYear();
  setLang(pickInitialLang(), false);
})();
