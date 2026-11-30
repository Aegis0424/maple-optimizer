// 환산주스탯 "헥사 강화 순서 추천" 화면에서 개발자도구 콘솔에 붙여 넣어 실행한다.
// 각 단계 아이콘에 포커스를 줘 툴팁을 띄우고, 툴팁 문장을 그대로 모아 CSV로 내려받는다.
(async () => {
  const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
  const tierOf = (el) => {
    const hr = el.closest('.relative.cursor-pointer')?.querySelector('hr');
    const bg = hr?.style.backgroundColor || '';
    const m = bg.match(/--([\w-]+)/);
    return m ? m[1].replace('outline-', '').replace('-primary', '').replace('-high', '') : '';
  };
  const job = [...document.querySelectorAll('div,span')].map((e) => e.textContent.trim())
    .find((t) => /^직업\s*:/.test(t))?.replace(/^직업\s*:\s*/, '').replace(/다른 기준으로 보기.*$/, '').trim() || '';

  const triggers = [...document.querySelectorAll('button[data-slot="tooltip-trigger"]')]
    .filter((b) => b.querySelector('img[src*="/hexaskill/"]'));
  if (!triggers.length) {
    console.warn('헥사 강화 순서 아이콘을 찾지 못했습니다. 해당 화면에서 실행하세요.');
    return;
  }

  const rows = [];
  for (let i = 0; i < triggers.length; i++) {
    const b = triggers[i];
    const img = b.querySelector('img');
    const box = b.parentElement;
    const level = box?.querySelector('div.absolute')?.textContent.trim() || '';
    b.scrollIntoView({ block: 'center' });
    b.dispatchEvent(new PointerEvent('pointermove', { bubbles: true }));
    b.focus();
    // 이전 단계 툴팁이 남아 있을 수 있으므로 이 단계의 "a→레벨" 문구가 보일 때까지 기다린다.
    const want = `→${level} 레벨`;
    const head = img.alt.split('/')[0].trim();
    let text = '';
    for (let t = 0; t < 25; t++) {
      await sleep(60);
      const tips = [...document.querySelectorAll('[data-slot="tooltip-content"], [role="tooltip"], [data-radix-popper-content-wrapper]')];
      const hit = tips.map((x) => x.innerText.trim()).find((x) => x.includes(want) && x.includes(head));
      if (hit) {
        text = hit;
        break;
      }
    }
    rows.push({ step: i + 1, tier: tierOf(b), core: img.alt, level, tooltip: text.split(/\n/).map((x) => x.trim()).filter(Boolean).join(' | ') });
    b.blur();
    b.dispatchEvent(new PointerEvent('pointerleave', { bubbles: true }));
    await sleep(40);
  }

  const esc = (v) => `"${String(v).replace(/"/g, '""')}"`;
  const header = ['job', 'step', 'tier', 'core', 'level', 'tooltip'];
  const csv = '﻿' + [header.join(','), ...rows.map((r) => [job, r.step, r.tier, r.core, r.level, r.tooltip].map(esc).join(','))].join('\n');
  const a = document.createElement('a');
  a.href = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
  a.download = `hexa_order_${job || 'job'}_${new Date().toISOString().slice(0, 10)}.csv`;
  a.click();
  const empty = rows.filter((r) => !r.tooltip).length;
  console.log(`${rows.length}단계 저장, 툴팁 비어 있는 단계 ${empty}개`);
  console.table(rows.slice(0, 10));
})();
