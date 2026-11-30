import { useEffect, useState } from 'react'
import { api, formatMeso, getAdminToken, setAdminToken } from '../api.js'

const CSV_HEADER = 'item_name,slot,set_name,job_group,starforce,nostar,str,dex,int,luk,str_pct,dex_pct,int_pct,luk_pct,all_pct,atk,matk,atk_pct,matk_pct,boss,ied,dmg,cd,price,world,scissors,collected_week,icon_url'
const CSV_EXAMPLE = '에테르넬 나이트헬름,모자,에테르넬,전사,22,false,340,200,0,0,30,0,0,0,0,140,0,0,0,0,0,0,0,9800000000,스카니아,3,2026-11-30,'

function Message({ msg }) {
  if (!msg) return null
  return <p className={msg.error ? 'error-text' : 'ok-text'}>{msg.text}</p>
}

function SundayTab({ settings, reload }) {
  const [msg, setMsg] = useState(null)
  const [status, setStatus] = useState(null)
  const enabled = settings.sunday_popup_enabled === 'true'
  const auto = (settings.sunday_popup_auto ?? 'true') === 'true'
  const [link, setLink] = useState(settings.sunday_popup_link || '')
  const [imgVer, setImgVer] = useState(Date.now())
  const [hasImage, setHasImage] = useState(true)
  useEffect(() => { setLink(settings.sunday_popup_link || '') }, [settings.sunday_popup_link])
  const loadStatus = (refresh) => api.admin.sundayStatus(refresh).then(setStatus).catch((e) => setMsg({ text: e.message, error: true }))
  useEffect(() => { loadStatus(false) }, [])
  const save = (body, text) => api.admin.putSettings(body)
    .then(() => { setMsg({ text }); reload(); loadStatus(false) })
    .catch((e) => setMsg({ text: e.message, error: true }))
  const upload = (e) => {
    const f = e.target.files?.[0]
    if (!f) return
    api.admin.uploadPopup(f).then((r) => { setMsg({ text: r.message }); setHasImage(true); setImgVer(Date.now()) })
      .catch((er) => setMsg({ text: er.message, error: true }))
    e.target.value = ''
  }
  return (
    <div className="stack">
      <div className="card">
        <h3>지금 상태</h3>
        {!status ? <p className="muted">확인 중…</p> : (
          <>
            <p>
              <span className={`badge ${status.show ? 'good' : ''}`}>{status.show ? '팝업 노출 중' : '팝업 꺼짐'}</span>
              {status.source && <span className="muted small"> ({status.source === 'auto' ? '공지 자동 감지' : '관리자가 켬'})</span>}
            </p>
            {status.notice
              ? <p>감지된 공지: <a href={status.notice.url} target="_blank" rel="noopener noreferrer">{status.notice.title}</a> · {status.notice.start?.slice(0, 16)} ~ {status.notice.end?.slice(0, 16)}</p>
              : <p className="muted">지금 기간에 해당하는 썬데이 메이플 공지가 없습니다.</p>}
            {status.found?.length > 0 && (
              <p className="muted small">최근 이벤트 공지 중 썬데이: {status.found.map((f) => `${f.title} (${String(f.start).slice(0, 10)})`).join(' / ')}</p>
            )}
            {status.error && <p className="error-text small">공지 조회 오류: {status.error}</p>}
            <button type="button" className="ghost" onClick={() => loadStatus(true)}>공지 다시 확인</button>
          </>
        )}
      </div>
      <label className="toggle"><input type="checkbox" checked={auto}
        onChange={() => save({ sunday_popup_auto: String(!auto) }, '자동 감지 설정을 저장했습니다.')} />
        자동: 넥슨 이벤트 공지에서 썬데이 메이플이 감지되면 시작 이틀 전부터 종료까지 팝업 (위 버튼과 별개로 동작)</label>
      <div className="sunday-switch">
        <div>
          <strong>팝업 띄우기</strong>
          <div className="muted small">켜 두면 요일과 관계없이 내릴 때까지 모든 접속자에게 보입니다. 사용자가 "오늘 하루 보지 않기"를 누르면 그날은 안 보입니다. 금요일 공개 직후 켜고, 이벤트가 끝나면 끄세요.</div>
        </div>
        <button type="button" className={enabled ? 'ghost' : ''}
          onClick={() => save({ sunday_popup_enabled: String(!enabled) }, enabled ? '팝업을 내렸습니다.' : '팝업을 띄웠습니다.')}>
          {enabled ? '팝업 내리기' : '팝업 띄우기'}
        </button>
      </div>
      <label>공지를 못 찾았을 때 이동할 주소
        <div className="row"><input value={link} onChange={(e) => setLink(e.target.value)} /><button onClick={() => save({ sunday_popup_link: link }, '링크를 저장했습니다.')}>저장</button></div>
      </label>
      <label>썬데이 메이플 이미지 업로드<input type="file" accept="image/*" onChange={upload} /></label>
      <div className="popup-preview">
        <span className="muted small">현재 등록된 이미지</span>
        {hasImage
          ? <img src={`/api/public/popup-image?v=${imgVer}`} alt="등록된 팝업 이미지" onError={() => setHasImage(false)} />
          : <span className="muted small">등록된 이미지가 없습니다. 이미지가 없으면 기본 문구 배너가 보입니다.</span>}
      </div>
      <div><a className="button ghost-link" href="/?previewSunday=1" target="_blank" rel="noopener noreferrer">팝업 미리보기 (새 탭)</a></div>
      <p className="muted small">공지를 감지하면 팝업의 링크는 그 공지로, 아니면 위 주소로 연결됩니다. 미리보기는 켜기·끄기·"오늘 하루 보지 않기"와 관계없이 팝업을 띄웁니다.</p>
      <Message msg={msg} />
    </div>
  )
}

function RadianceTab() {
  const [rows, setRows] = useState([])
  const [msg, setMsg] = useState(null)
  const load = () => api.admin.radianceWatches().then((r) => setRows(r.watches)).catch((e) => setMsg({ text: e.message, error: true }))
  useEffect(() => { load() }, [])
  const run = () => api.admin.radianceRun()
    .then((r) => { setMsg({ text: `알림 ${r.watches}개 확인 · 새 매물 ${r.newHits}건 · 메일 ${r.mailed}건${r.mailEnabled ? '' : ' (메일 설정 없음)'}` }); load() })
    .catch((e) => setMsg({ text: e.message, error: true }))
  return (
    <div className="stack">
      <p>광휘 매물은 매물 CSV에 <code>set_name</code>을 <code>광휘의 보스</code>로 넣어 올리면 됩니다. 올리면 알림 매칭이 바로 돌고, 이후에도 매시 10분에 자동으로 확인합니다. 광휘 매물은 템세팅 추천에는 쓰이지 않습니다.</p>
      <div><button onClick={run}>지금 매칭 실행</button></div>
      <Message msg={msg} />
      <div className="table-wrap">
        <table>
          <thead><tr><th>ID</th><th>메일</th><th>직업</th><th>부위</th><th>★</th><th>주스탯%</th><th>가격 상한</th><th>상태</th><th>기록</th><th>등록</th></tr></thead>
          <tbody>
            {rows.map((w) => (
              <tr key={w.id}>
                <td>{w.id}</td><td>{w.email || '-'}</td><td>{w.jobGroup || '전체'}</td><td>{w.slot}</td><td>{w.minStar}</td>
                <td>{w.minPct ?? '-'}</td><td>{w.maxPrice ? formatMeso(w.maxPrice) : '-'}</td>
                <td>{w.active ? '켜짐' : '정지'}</td><td>{w.hits}</td><td>{w.createdAt?.slice(0, 10)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  )
}

function ListingTab() {
  const [rows, setRows] = useState([])
  const [msg, setMsg] = useState(null)
  const [material, setMaterial] = useState({ itemName: '솔 에르다 조각', unitPrice: '', week: '' })
  const load = () => api.admin.listings().then(setRows).catch((e) => setMsg({ text: e.message, error: true }))
  useEffect(() => { load() }, [])

  const upload = (e) => {
    const f = e.target.files?.[0]
    if (!f) return
    api.admin.uploadListings(f).then((r) => {
      setMsg({ text: `${r.inserted}건 등록, 가위 0회 ${r.skippedScissorsZero}건 제외${r.errors.length ? `, 오류 ${r.errors.length}건: ${r.errors.slice(0, 3).join(' / ')}` : ''}`, error: r.errors.length > 0 })
      load()
    }).catch((er) => setMsg({ text: er.message, error: true }))
    e.target.value = ''
  }
  const template = () => {
    const blob = new Blob(['﻿' + CSV_HEADER + '\n' + CSV_EXAMPLE + '\n'], { type: 'text/csv;charset=utf-8' })
    const a = document.createElement('a')
    a.href = URL.createObjectURL(blob)
    a.download = 'listings_template.csv'
    a.click()
  }
  const removeDemo = () => {
    if (!window.confirm('데모 매물·데모 재료 시세를 지우고 데모 보스 컷을 비웁니다. 계속할까요?')) return
    api.admin.deleteDemo().then((r) => { setMsg({ text: `매물 ${r.listingsDeleted}건 삭제, 보스 ${r.bossesCleared}개 컷 비움` }); load() })
      .catch((e) => setMsg({ text: e.message, error: true }))
  }
  const saveMaterial = () => api.admin.putMaterial({ ...material, unitPrice: Number(material.unitPrice) })
    .then((r) => setMsg({ text: r.message })).catch((e) => setMsg({ text: e.message, error: true }))

  return (
    <div className="stack">
      <p>캡처를 OCR로 정리한 CSV를 올립니다. 급처 매물과 가위 0회 매물은 넣지 않습니다(가위 0회는 서버에서도 걸러냅니다). 수치는 % 단위(예: 30 = 30%)입니다.</p>
      <div className="row">
        <button className="ghost" onClick={template}>CSV 양식 받기</button>
        <label className="button">CSV 업로드<input type="file" accept=".csv" hidden onChange={upload} /></label>
        <button className="ghost danger" onClick={removeDemo}>데모 데이터 삭제</button>
      </div>
      <div className="row">
        <input value={material.itemName} onChange={(e) => setMaterial({ ...material, itemName: e.target.value })} />
        <input placeholder="개당 가격(메소)" value={material.unitPrice} onChange={(e) => setMaterial({ ...material, unitPrice: e.target.value })} />
        <input type="date" value={material.week} onChange={(e) => setMaterial({ ...material, week: e.target.value })} />
        <button onClick={saveMaterial}>재료 시세 저장</button>
      </div>
      <Message msg={msg} />
      <div className="table-wrap">
        <table>
          <thead><tr><th>수집일</th><th>부위</th><th>아이템</th><th>★</th><th>세트</th><th>직업군</th><th>월드</th><th>가위</th><th>가격</th><th></th></tr></thead>
          <tbody>
            {rows.map((r) => (
              <tr key={r.id}>
                <td>{r.collectedWeek}</td><td>{r.slot}</td>
                <td>{r.itemName}{r.demo && <span className="badge warn">데모</span>}{r.nostar && <span className="badge">노스타</span>}</td>
                <td>{r.starforce}</td><td>{r.setName}</td><td>{r.jobGroup}</td><td>{r.world}</td><td>{r.scissors}</td>
                <td>{formatMeso(r.price)}</td>
                <td><button className="ghost small" onClick={() => api.admin.deleteListing(r.id).then(load)}>삭제</button></td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  )
}

const EMPTY_BOSS = { name: '', difficulty: '노말', pdr: 380, h100: '', bossLevel: '', reqArcane: 0, reqAuthentic: 0, maxParty: 6, minLow: 0.9, minHigh: 1.1, safeLow: 2.0, safeHigh: 2.0, note: '', sortOrder: 1000 }

function BossTab() {
  const [rows, setRows] = useState([])
  const [draft, setDraft] = useState(EMPTY_BOSS)
  const [msg, setMsg] = useState(null)
  const load = () => api.bosses().then(setRows)
  useEffect(() => { load() }, [])
  const norm = (b) => ({ ...b, pdr: Number(b.pdr), h100: b.h100 === '' || b.h100 === null ? null : Number(b.h100), bossLevel: b.bossLevel === '' || b.bossLevel == null ? null : Number(b.bossLevel), reqArcane: Number(b.reqArcane || 0), reqAuthentic: Number(b.reqAuthentic || 0), maxParty: Number(b.maxParty || 6), forceVerified: b.forceVerified === true || b.forceVerified === 'true', minLow: Number(b.minLow), minHigh: Number(b.minHigh), safeLow: Number(b.safeLow), safeHigh: Number(b.safeHigh), sortOrder: Number(b.sortOrder) })
  const edit = (id, k, v) => setRows((rs) => rs.map((r) => (r.id === id ? { ...r, [k]: v } : r)))
  const save = (r) => api.admin.updateBoss(r.id, norm(r)).then(() => setMsg({ text: `${r.difficulty} ${r.name} 저장` })).catch((e) => setMsg({ text: e.message, error: true }))
  const create = () => api.admin.createBoss(norm(draft)).then(() => { setDraft(EMPTY_BOSS); load() }).catch((e) => setMsg({ text: e.message, error: true }))
  const fields = ['difficulty', 'name', 'bossLevel', 'pdr', 'reqArcane', 'reqAuthentic', 'maxParty', 'h100', 'minLow', 'minHigh', 'safeLow', 'sortOrder', 'note']
  const labels = { difficulty: '난이도', name: '보스', pdr: '방어율%', h100: '배율100% 환산', bossLevel: '레벨', reqArcane: '요구 아케인', reqAuthentic: '요구 어센틱', maxParty: '최대 인원', minLow: '최소컷', minHigh: '솔플 가능', safeLow: '여유컷', safeHigh: '여유 상한', sortOrder: '순서', note: '메모' }
  return (
    <div className="stack">
      <p>배율 100% 환산(H100)은 「보스컷 데이터」 탭에서 메이플스카우터 CSV로 자동 계산됩니다. 배율 하한·상한은 1.10 = 110% 형식입니다.</p>
      <div className="table-wrap">
        <table>
          <thead><tr><th></th>{fields.map((f) => <th key={f}>{labels[f]}</th>)}<th>표본</th><th>보정값(ln)</th><th></th></tr></thead>
          <tbody>
            {rows.map((r) => (
              <tr key={r.id}>
                <td>{r.iconUrl && <img src={r.iconUrl} alt="" className="boss-icon" title={r.bossCode} />}</td>
                {fields.map((f) => (
                  <td key={f}><input className="cell" value={r[f] ?? ''} onChange={(e) => edit(r.id, f, e.target.value)} /></td>
                ))}
                <td>{r.sampleCount}{r.forceVerified ? '' : <span className="badge warn" title="요구 포스·레벨 추정값">확인</span>}</td>
                <td>{r.lnScale ?? <span className="muted small">공통</span>}</td>
                <td className="nowrap">
                  {r.demo && <span className="badge warn">데모</span>}
                  <button className="small" onClick={() => save(r)}>저장</button>
                  <button className="ghost small danger" onClick={() => window.confirm('삭제할까요?') && api.admin.deleteBoss(r.id).then(load)}>삭제</button>
                </td>
              </tr>
            ))}
            <tr>
              <td></td>
              {fields.map((f) => (
                <td key={f}><input className="cell" placeholder={labels[f]} value={draft[f] ?? ''} onChange={(e) => setDraft({ ...draft, [f]: e.target.value })} /></td>
              ))}
              <td></td><td></td>
              <td><button className="small" onClick={create}>추가</button></td>
            </tr>
          </tbody>
        </table>
      </div>
      <Message msg={msg} />
    </div>
  )
}

function BossCutTab() {
  const [summary, setSummary] = useState(null)
  const [result, setResult] = useState(null)
  const [msg, setMsg] = useState(null)
  const [busy, setBusy] = useState(false)
  const load = () => api.admin.bossCut().then(setSummary).catch((e) => setMsg({ text: e.message, error: true }))
  useEffect(() => { load() }, [])
  const upload = (e) => {
    const files = [...(e.target.files || [])]
    if (!files.length) return
    setBusy(true)
    api.admin.uploadBossCut(files).then((r) => {
      setMsg({ text: `파일 ${r.files}개 · 새 표본 ${r.inserted}건 · 중복 ${r.duplicated}건${r.errors.length ? ` · 오류 ${r.errors.length}건: ${r.errors.slice(0, 3).join(' / ')}` : ''}`, error: r.errors.length > 0 })
      setResult({ type: 'fit', data: r.fit })
      load()
    }).catch((er) => setMsg({ text: er.message, error: true })).finally(() => setBusy(false))
    e.target.value = ''
  }
  const refit = () => api.admin.refitBossCut().then((r) => { setResult({ type: 'fit', data: r }); load() })
  const calibrate = () => {
    if (!window.confirm('표본 캐릭터를 넥슨 API로 조회해 환산 배율을 다시 맞춥니다. 캐릭터 수 × 7회 호출이 발생합니다. 진행할까요?')) return
    setBusy(true)
    api.admin.calibrateBossCut().then((r) => { setResult({ type: 'cal', data: r }); load() })
      .catch((e) => setMsg({ text: e.message, error: true })).finally(() => setBusy(false))
  }
  return (
    <div className="stack">
      <p>메이플스카우터 캐릭터 페이지에서 보스컷 스크립트로 받은 CSV를 여러 개 한 번에 올릴 수 있습니다. 올리면 보스별 배율 100% 환산(H100)과 공통 지수 k가 다시 계산됩니다.</p>
      <ol className="small">
        <li>CSV 업로드 → 보스 곡선(H100, k) 자동 계산</li>
        <li>「환산 보정 실행」 → 표본 캐릭터를 수집일 전날 기준으로 넥슨 API 조회, 자체 환산과 사이트 환산의 비율(보스별 환산배율) 저장</li>
      </ol>
      <div className="row">
        <label className="button">{busy ? '처리 중…' : 'CSV 업로드 (여러 개 선택)'}<input type="file" accept=".csv" multiple hidden onChange={upload} disabled={busy} /></label>
        <button className="ghost" onClick={refit} disabled={busy}>곡선 다시 계산</button>
        <button onClick={calibrate} disabled={busy}>환산 보정 실행</button>
      </div>
      <Message msg={msg} />
      {summary && (
        <p className="muted small">표본 {summary.samples}건 · 캐릭터 {summary.characters.length}명 · {summary.model} · 보정값 {summary.lnScale}{summary.calibratedAt ? '' : ' (보정 전 기본값)'}</p>
      )}
      {result?.type === 'fit' && (
        <div className="table-wrap">
          <table>
            <thead><tr><th>보스</th><th>표본</th><th>H100</th><th>최대 오차</th></tr></thead>
            <tbody>
              {result.data.bosses.map((b) => (
                <tr key={b.bossCode}><td>{b.boss}</td><td>{b.samples}</td><td>{b.h100.toLocaleString()}</td>
                  <td className={b.maxErrorPct > 8 ? 'error-text' : ''}>{b.maxErrorPct}%</td></tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {result?.type === 'cal' && (
        <div className="stack">
          <p>보정값 <strong>{result.data.lnScale ?? '-'}</strong> · 캐릭터별 상단 헥환 오차 중앙값 {result.data.medianDiffPct ?? '-'}%</p>
          {result.data.message && <p className={result.data.lnScale == null ? 'error-text' : ''}>{result.data.message}</p>}
          {result.data.failures.length > 0 && <ul className="warnings">{result.data.failures.map((f) => <li key={f}>{f}</li>)}</ul>}
          <div className="table-wrap">
            <table>
              <thead><tr><th>캐릭터</th><th>직업</th><th>조회일</th><th>표본</th><th>스카우터 헥환</th><th>계산 헥환</th><th>차이</th></tr></thead>
              <tbody>
                {result.data.characters.map((c) => (
                  <tr key={c.nickname + c.date}><td>{c.nickname}</td><td>{c.job}</td><td>{c.date}</td><td>{c.samples}</td><td>{c.siteHwansan?.toLocaleString() ?? '-'}</td><td>{c.ourHwansan?.toLocaleString() ?? '-'}</td><td className={Math.abs(c.diffPct ?? 0) > 8 ? 'error-text' : ''}>{c.diffPct ?? '-'}%</td></tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}
      {summary && (
        <div className="table-wrap">
          <table>
            <thead><tr><th>닉네임</th><th>표본</th><th>수집 시각</th><th></th></tr></thead>
            <tbody>
              {summary.characters.map((c) => (
                <tr key={c.nickname}>
                  <td>{c.nickname}</td><td>{c.samples}</td><td className="small">{new Date(c.crawled_at).toLocaleString('ko-KR')}</td>
                  <td><button className="ghost small danger" onClick={() => window.confirm(`${c.nickname} 표본을 지울까요?`) && api.admin.deleteBossCut(c.nickname).then(load)}>삭제</button></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  )
}

function CalibrationTab() {
  const [bosses, setBosses] = useState([])
  const [samples, setSamples] = useState([])
  const [form, setForm] = useState({ characterName: '', bossId: '', sitePercent: '', siteHwansan: '' })
  const [msg, setMsg] = useState(null)
  const [applied, setApplied] = useState(null)
  const load = () => api.admin.samples().then(setSamples)
  useEffect(() => { api.bosses().then(setBosses); load() }, [])
  const add = (e) => {
    e.preventDefault()
    api.admin.addSample({
      characterName: form.characterName,
      bossId: Number(form.bossId),
      sitePercent: Number(form.sitePercent),
      siteHwansan: form.siteHwansan ? Number(form.siteHwansan) : null
    }).then((r) => { setMsg({ text: `${r.characterName}(${r.job}) 추가, 자체 환산 ${r.ourXRef.toLocaleString()}` }); load() })
      .catch((er) => setMsg({ text: er.message, error: true }))
  }
  const apply = () => api.admin.applyCalibration().then(setApplied).catch((e) => setMsg({ text: e.message, error: true }))
  const bossName = (id) => { const b = bosses.find((x) => x.id === id); return b ? `${b.difficulty} ${b.name}` : id }
  const chars = new Set(samples.map((s) => s.characterName)).size
  return (
    <div className="stack">
      <div className="callout">
        <strong>표본 수 가이드</strong>
        <ol>
          <li>파일럿: 직업 3개(렌 포함) × 3명 = 9명. 오차가 얼마나 퍼지는지 먼저 봅니다.</li>
          <li>기본 수집: MVP 직업마다 3명 이상, 합계 30명 이상.</li>
          <li>유지: 시세 갱신 때 주 3~5명 추가.</li>
        </ol>
        <p className="small">캐릭터 1명을 환산주스탯에서 조회하면 모든 보스의 배율이 나오므로, 같은 캐릭터로 여러 보스 표본을 넣으면 됩니다. 사이트 기본 도핑 체크 그대로 조회하세요. 보스별 95% 신뢰구간이 ±3% 안이면 그 보스는 충분합니다.</p>
        <p className="small">현재 표본: 캐릭터 {chars}명, 행 {samples.length}개</p>
      </div>
      <form className="form-grid" onSubmit={add}>
        <label>닉네임<input value={form.characterName} onChange={(e) => setForm({ ...form, characterName: e.target.value })} required /></label>
        <label>보스
          <select value={form.bossId} onChange={(e) => setForm({ ...form, bossId: e.target.value })} required>
            <option value="" disabled>선택</option>
            {bosses.map((b) => <option key={b.id} value={b.id}>{b.difficulty} {b.name}</option>)}
          </select>
        </label>
        <label>사이트 배율(%)<input value={form.sitePercent} onChange={(e) => setForm({ ...form, sitePercent: e.target.value })} required /></label>
        <label>사이트 헥사환산(선택)<input value={form.siteHwansan} onChange={(e) => setForm({ ...form, siteHwansan: e.target.value })} /></label>
        <div className="full row"><button type="submit">표본 추가</button><button type="button" className="ghost" onClick={apply}>표본으로 H100·스케일 갱신</button></div>
      </form>
      <Message msg={msg} />
      {applied && (
        <div className="card">
          <p>보정값 {applied.lnScale} (표본 {applied.scaleSamples}개)</p>
          <table>
            <thead><tr><th>보스</th><th>표본</th><th>H100</th><th>상대 퍼짐</th><th>95% 구간</th><th>충분</th></tr></thead>
            <tbody>
              {applied.bosses.map((b) => (
                <tr key={b.bossId}><td>{b.boss}</td><td>{b.samples}</td><td>{b.h100?.toLocaleString() ?? '-'}</td>
                  <td>{b.relativeSpreadPct ?? '-'}%</td><td>{b.ci95Pct != null ? `±${b.ci95Pct}%` : '-'}</td><td>{b.enough ? '예' : '아니오'}</td></tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      <div className="table-wrap">
        <table>
          <thead><tr><th>닉네임</th><th>직업</th><th>보스</th><th>사이트 배율</th><th>사이트 환산</th><th>자체 환산</th><th></th></tr></thead>
          <tbody>
            {samples.map((s) => (
              <tr key={s.id}><td>{s.characterName}</td><td>{s.job}</td><td>{bossName(s.bossId)}</td><td>{s.siteRatio}%</td>
                <td>{s.siteHwansan ?? '-'}</td><td>{Math.round(s.ourXRef).toLocaleString()}</td>
                <td><button className="ghost small" onClick={() => api.admin.deleteSample(s.id).then(load)}>삭제</button></td></tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  )
}

function StarforceTab() {
  const [rows, setRows] = useState([])
  const [msg, setMsg] = useState(null)
  useEffect(() => {
    api.admin.starforce().then((m) => {
      const list = Object.values(m || {})
      if (list.length) setRows(list)
      else setRows(Array.from({ length: 22 }, (_, i) => ({ star: i, success: '', destroy: '', costLv200: '', costLv250: '' })))
    })
  }, [])
  const edit = (i, k, v) => setRows((rs) => rs.map((r, j) => (j === i ? { ...r, [k]: v } : r)))
  const save = () => {
    const clean = rows.filter((r) => r.success !== '' && r.success !== null).map((r) => ({
      star: Number(r.star), success: Number(r.success), destroy: Number(r.destroy || 0),
      costLv200: Number(r.costLv200 || 0), costLv250: Number(r.costLv250 || 0),
      recoveryMesoLv200: r.recoveryMesoLv200 === '' || r.recoveryMesoLv200 == null ? null : Number(r.recoveryMesoLv200),
      spares: r.spares === '' || r.spares == null ? null : Number(r.spares)
    }))
    api.admin.putStarforce(clean).then((r) => setMsg({ text: r.message })).catch((e) => setMsg({ text: e.message, error: true }))
  }
  return (
    <div className="stack">
      <p>노스타 모드에 쓰는 표입니다. 2026-03-19 이후 규칙(실패 시 유지, 15~22성 흔적 복구)과 스타캐치 보정 확률이 기본으로 들어 있습니다(출처: mapletiptip.com · itemrice.com, 200제 기준). 복구 메소·장비 수는 파괴 시 흔적 복구 비용입니다. 샤이닝 스타포스 배수(비용 0.7·파괴 0.7·복구 0.8)는 「설정」 탭의 sunday_* 항목에서 바꿉니다.</p>
      <div className="table-wrap">
        <table>
          <thead><tr><th>현재 ★</th><th>성공</th><th>파괴</th><th>200제 비용</th><th>250제 비용</th><th>복구 메소(200제)</th><th>복구 장비 수</th></tr></thead>
          <tbody>
            {rows.map((r, i) => (
              <tr key={r.star}>
                <td>{r.star} → {Number(r.star) + 1}</td>
                {['success', 'destroy', 'costLv200', 'costLv250', 'recoveryMesoLv200', 'spares'].map((k) => (
                  <td key={k}><input className="cell" value={r[k] ?? ''} onChange={(e) => edit(i, k, e.target.value)} /></td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <button onClick={save}>저장</button>
      <Message msg={msg} />
    </div>
  )
}

function HexaTab() {
  const [rows, setRows] = useState([])
  const [draft, setDraft] = useState({ job: '렌', fdPerFragment: '', source: '' })
  const [msg, setMsg] = useState(null)
  const load = () => api.admin.hexa().then(setRows)
  useEffect(() => { load() }, [])
  const save = () => api.admin.putHexa({ ...draft, fdPerFragment: Number(draft.fdPerFragment) })
    .then(() => { setMsg({ text: '저장했습니다.' }); load() }).catch((e) => setMsg({ text: e.message, error: true }))
  return (
    <div className="stack">
      <p>직업별 솔 에르다 조각 1개당 최종 데미지 증가(%)입니다. MVP는 «풀강 딜 상승률 ÷ 풀강 필요 조각» 평균값을 넣고, 출처를 함께 적습니다.</p>
      <div className="row">
        <input placeholder="직업명(API 표기)" value={draft.job} onChange={(e) => setDraft({ ...draft, job: e.target.value })} />
        <input placeholder="조각당 최종뎀 %" value={draft.fdPerFragment} onChange={(e) => setDraft({ ...draft, fdPerFragment: e.target.value })} />
        <input placeholder="출처" value={draft.source} onChange={(e) => setDraft({ ...draft, source: e.target.value })} />
        <button onClick={save}>저장</button>
      </div>
      <Message msg={msg} />
      <table>
        <thead><tr><th>직업</th><th>조각당 최종뎀(%)</th><th>출처</th><th></th></tr></thead>
        <tbody>
          {rows.map((r) => (
            <tr key={r.job}><td>{r.job}</td><td>{r.fdPerFragment}</td><td>{r.source}</td>
              <td><button className="ghost small" onClick={() => api.admin.deleteHexa(r.job).then(load)}>삭제</button></td></tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

function SettingsTab({ list, reload }) {
  const [draft, setDraft] = useState({})
  const [msg, setMsg] = useState(null)
  useEffect(() => { setDraft(Object.fromEntries(list.map((s) => [s.key, s.value]))) }, [list])
  const save = () => api.admin.putSettings(draft).then(() => { setMsg({ text: '저장했습니다.' }); reload() }).catch((e) => setMsg({ text: e.message, error: true }))
  return (
    <div className="stack">
      <table>
        <tbody>
          {list.map((s) => (
            <tr key={s.key}>
              <td className="nowrap"><code>{s.key}</code></td>
              <td><input className="cell wide" value={draft[s.key] ?? ''} onChange={(e) => setDraft({ ...draft, [s.key]: e.target.value })} /></td>
              <td className="small muted">{s.description}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <button onClick={save}>저장</button>
      <Message msg={msg} />
    </div>
  )
}

const TABS = [
  ['sunday', '썬데이 팝업'], ['listing', '시세'], ['bosscut', '보스컷 데이터'], ['boss', '보스 컷'], ['calibration', '배율 보정(수동)'],
  ['starforce', '스타포스 확률표'], ['hexa', '헥사 계수(미사용)'], ['radiance', '광휘 알림'], ['settings', '설정']
]

export default function Admin() {
  const [token, setToken] = useState(getAdminToken())
  const [authed, setAuthed] = useState(false)
  const [error, setError] = useState('')
  const [tab, setTab] = useState('sunday')
  const [settingsList, setSettingsList] = useState([])

  const loadSettings = () => api.admin.settings().then(setSettingsList)
  const login = (e) => {
    e?.preventDefault()
    setAdminToken(token)
    api.admin.ping().then(() => { setAuthed(true); setError(''); loadSettings() })
      .catch((er) => { setAuthed(false); setError(er.message) })
  }
  useEffect(() => { if (getAdminToken()) login() }, [])

  if (!authed) {
    return (
      <form className="card narrow" onSubmit={login}>
        <h2>관리자</h2>
        <label>관리자 토큰<input type="password" value={token} onChange={(e) => setToken(e.target.value)} /></label>
        <button type="submit">들어가기</button>
        {error && <p className="error-text">{error}</p>}
      </form>
    )
  }
  const settingsMap = Object.fromEntries(settingsList.map((s) => [s.key, s.value]))
  return (
    <div className="stack">
      <div className="tabs">
        {TABS.map(([k, l]) => <button key={k} className={tab === k ? 'tab active' : 'tab'} onClick={() => setTab(k)}>{l}</button>)}
        <button className="tab" onClick={() => { setAdminToken(''); setAuthed(false) }}>로그아웃</button>
      </div>
      <section className="card">
        {tab === 'sunday' && <SundayTab settings={settingsMap} reload={loadSettings} />}
        {tab === 'listing' && <ListingTab />}
        {tab === 'bosscut' && <BossCutTab />}
        {tab === 'boss' && <BossTab />}
        {tab === 'calibration' && <CalibrationTab />}
        {tab === 'starforce' && <StarforceTab />}
        {tab === 'hexa' && <HexaTab />}
        {tab === 'radiance' && <RadianceTab />}
        {tab === 'settings' && <SettingsTab list={settingsList} reload={loadSettings} />}
      </section>
    </div>
  )
}
