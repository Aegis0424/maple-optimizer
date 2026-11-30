(() => {
  const pctRe = /^\d{1,4}(\.\d+)?%$/;
  const statusRe = /^(불가능|파티|솔플)/;
  const valueRe = /^\d{1,3}(,\d{3})+$|^\d+$/;
  const DIFFS = ['EASY', 'NORMAL', 'HARD', 'CHAOS', 'EXTREME', 'CHAMPION', 'DESTINY'];
  const BADGES = ['LV', 'S', 'F'];

  const leaves = [...document.querySelectorAll('main *')]
    .filter(e => e.children.length === 0 && pctRe.test(e.textContent.trim()));
  const seen = new Set();
  const cards = [];
  for (const leaf of leaves) {
    let el = leaf;
    while (el && el !== document.body && !el.querySelector('img')) el = el.parentElement;
    if (!el || el === document.body || seen.has(el)) continue;
    const texts = [...el.querySelectorAll('*')]
      .filter(e => e.children.length === 0)
      .map(e => e.textContent.trim())
      .filter(Boolean);
    if (!texts.some(t => statusRe.test(t))) continue;
    seen.add(el);
    cards.push({ el, texts, img: el.querySelector('img') });
  }

  if (!cards.length) {
    alert('보스컷 카드를 찾지 못했습니다. 캐릭터 검색 후 결과가 보일 때 실행하세요.');
    return;
  }

  const nickname =
    decodeURIComponent((location.pathname.split('/').pop() || '')) !== 'result'
      ? decodeURIComponent(location.pathname.split('/').pop())
      : (prompt('닉네임을 입력하세요 (CSV 기록용)') || '');

  const now = new Date().toISOString();
  const rows = cards.map(({ el, texts, img }, idx) => {
    const status = texts.find(t => statusRe.test(t)) || '';
    const value = (texts.find(t => valueRe.test(t) && !BADGES.includes(t)) || '').replace(/,/g, '');
    const pct = (texts.find(t => pctRe.test(t)) || '').replace('%', '');
    const diff = texts.map(t => t.toUpperCase()).find(t => DIFFS.includes(t)) || '';
    const badges = texts.filter(t => BADGES.includes(t)).join('');
    const border = getComputedStyle(el).borderColor;
    return [nickname, idx, diff, status, value, pct, badges, border,
      img?.alt || '', img?.currentSrc || img?.src || '', now];
  });

  const header = ['nickname', 'idx', 'difficulty', 'status', 'stat_value', 'percent',
    'badges', 'border_color', 'img_alt', 'img_src', 'crawled_at'];
  const esc = v => `"${String(v).replace(/"/g, '""')}"`;
  const csv = '﻿' + [header, ...rows].map(r => r.map(esc).join(',')).join('\r\n');

  const a = document.createElement('a');
  a.href = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
  a.download = `bosscut_${nickname || 'unknown'}_${now.slice(0, 10)}.csv`;
  a.click();
  URL.revokeObjectURL(a.href);
  console.log(`보스 ${rows.length}개 → ${a.download}`);
})();