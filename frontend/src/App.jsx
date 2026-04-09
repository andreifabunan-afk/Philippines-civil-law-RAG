import { useState } from 'react'
import ChatWindow from './components/ChatWindow'

export default function App() {
  const [started, setStarted] = useState(false)

  if (!started) {
    return (
      <div className="landing">
        <div className="landing-card">
          <div className="lawyer-icon">⚖️</div>
          <h1 className="landing-title">Abogado AI</h1>
          <p className="landing-subtitle">Your Philippine Civil Law Assistant</p>
          <p className="landing-desc">
            Ask questions about the Civil Code of the Philippines — property rights,
            family law, obligations, contracts, and more.
          </p>
          <p className="landing-disclaimer">
            ⚠️ For informational purposes only. Not a substitute for formal legal advice.
          </p>
          <button className="start-btn" onClick={() => setStarted(true)}>
            Consult Now
          </button>
        </div>
      </div>
    )
  }

  return <ChatWindow />
}
