import { useEffect, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { api } from '../api.js'

const HIDE_KEY = 'mo_sunday_hide_date'

function todayKst() {
  return new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Seoul' }).format(new Date())
}

function hiddenToday() {
  try {
    return localStorage.getItem(HIDE_KEY) === todayKst()
  } catch {
    return false
  }
}

export default function SundayPopup() {
  const [params] = useSearchParams()
  const [info, setInfo] = useState(null)
  const [open, setOpen] = useState(false)
  const preview = params.get('previewSunday') === '1'

  useEffect(() => {
    api.publicSettings().then((s) => {
      setInfo(s)
      if ((s.showSundayPopup && !hiddenToday()) || preview) setOpen(true)
    }).catch(() => {})
  }, [preview])

  if (!open || !info) return null

  const hideToday = () => {
    try {
      localStorage.setItem(HIDE_KEY, todayKst())
    } catch {
      // 저장소를 쓸 수 없는 환경
    }
    setOpen(false)
  }

  return (
    <div className="modal-backdrop" role="dialog" aria-modal="true">
      <div className="modal">
        <a href={info.sundayPopupLink} target="_blank" rel="noreferrer" className="popup-image-link">
          {info.hasPopupImage
            ? <img src="/api/public/popup-image" alt="썬데이 메이플" className="popup-image" />
            : <div className="popup-placeholder">썬데이 메이플 이벤트 보러 가기</div>}
        </a>
        <div className="modal-body">
          <p><strong>오늘은 썬데이 메이플입니다.</strong> 샤이닝 스타포스, 미라클 데이, 파괴 확률 30% 감소 같은 강화 이벤트가 있는 주에는 매물이 늘어 실제 가격이 표시된 시세보다 낮을 수 있습니다.</p>
          <ul>
            <li>칠흑·에테르넬: 최근 가격이 내려가는 추세라 표시가보다 싸게 살 수 있습니다.</li>
            <li>아케인셰이드: 보통 ±5% 안에서 움직입니다.</li>
            <li>카오스 루타비스·앱솔랩스: 직접 만드는 경우가 거의 없어 이벤트 영향이 작습니다.</li>
          </ul>
          <p className="muted">시세 수집일: {info.latestWeek || '-'}</p>
        </div>
        <div className="modal-actions">
          <button className="ghost" onClick={hideToday}>오늘 하루 보지 않기</button>
          <button onClick={() => setOpen(false)}>닫기</button>
        </div>
      </div>
    </div>
  )
}
