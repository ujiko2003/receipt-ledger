import { useEffect, useState } from 'react'

type HealthState =
  | { kind: 'loading' }
  | { kind: 'ok'; status: string }
  | { kind: 'error'; message: string }

function App() {
  const [health, setHealth] = useState<HealthState>({ kind: 'loading' })

  useEffect(() => {
    const controller = new AbortController()
    fetch('/api/health', { signal: controller.signal })
      .then(async (res) => {
        if (!res.ok) throw new Error(`HTTP ${res.status}`)
        const body: { status: string } = await res.json()
        setHealth({ kind: 'ok', status: body.status })
      })
      .catch((e: unknown) => {
        if (controller.signal.aborted) return
        setHealth({ kind: 'error', message: e instanceof Error ? e.message : String(e) })
      })
    return () => controller.abort()
  }, [])

  return (
    <main>
      <h1>receipt-ledger</h1>
      <p>
        backend:{' '}
        {health.kind === 'loading' && '확인 중…'}
        {health.kind === 'ok' && <strong>{health.status}</strong>}
        {health.kind === 'error' && <span role="alert">연결 실패 ({health.message})</span>}
      </p>
    </main>
  )
}

export default App
