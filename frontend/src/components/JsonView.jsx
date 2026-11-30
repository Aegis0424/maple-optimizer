function isPrimitive(v) {
  return v === null || ['string', 'number', 'boolean'].includes(typeof v)
}

function ObjectTable({ rows }) {
  const cols = []
  rows.forEach((r) => {
    Object.entries(r || {}).forEach(([k, v]) => {
      if (isPrimitive(v) && !cols.includes(k) && !k.endsWith('_icon')) cols.push(k)
    })
  })
  if (cols.length === 0) return <pre className="json">{JSON.stringify(rows, null, 2)}</pre>
  return (
    <div className="table-wrap">
      <table>
        <thead><tr>{cols.map((c) => <th key={c}>{c}</th>)}</tr></thead>
        <tbody>
          {rows.map((r, i) => (
            <tr key={i}>{cols.map((c) => <td key={c}>{r?.[c] === null || r?.[c] === undefined ? '' : String(r[c])}</td>)}</tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

export default function JsonView({ data }) {
  if (!data) return null
  const entries = Object.entries(data)
  const scalars = entries.filter(([, v]) => isPrimitive(v))
  const arrays = entries.filter(([, v]) => Array.isArray(v) && v.length > 0)
  const objects = entries.filter(([, v]) => v && typeof v === 'object' && !Array.isArray(v))
  return (
    <div className="json-view">
      {scalars.length > 0 && (
        <dl className="kv">
          {scalars.map(([k, v]) => (
            <div key={k}><dt>{k}</dt><dd>{v === null ? '-' : String(v)}</dd></div>
          ))}
        </dl>
      )}
      {arrays.map(([k, v]) => (
        <div key={k} className="json-block">
          <h4>{k}</h4>
          {v.every((x) => x && typeof x === 'object') ? <ObjectTable rows={v} /> : <p>{v.join(', ')}</p>}
        </div>
      ))}
      {objects.map(([k, v]) => (
        <details key={k} className="json-block">
          <summary>{k}</summary>
          <JsonView data={v} />
        </details>
      ))}
    </div>
  )
}
