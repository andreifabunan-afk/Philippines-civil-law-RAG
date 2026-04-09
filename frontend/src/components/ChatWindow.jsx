import { useState, useRef, useEffect } from 'react'
import MessageBubble from './MessageBubble'
import TypingIndicator from './TypingIndicator'

const SUGGESTED = [
  'What are the grounds for legal separation?',
  'What is the difference between void and voidable marriages?',
  'What are my rights as a property co-owner?',
  'How is succession handled under the Civil Code?',
  'What constitutes a valid contract in the Philippines?',
]

export default function ChatWindow() {
  const [messages, setMessages] = useState([
    {
      role: 'assistant',
      content: `Good day! I am **Abogado AI**, your Philippine Civil Law assistant.\n\nI can help you understand your rights and obligations under the **Civil Code of the Philippines** — covering family law, property, contracts, obligations, and succession.\n\nHow may I assist you today?`,
    },
  ])
  const [input, setInput] = useState('')
  const [loading, setLoading] = useState(false)
  const [debateMode, setDebateMode] = useState(false)
  const bottomRef = useRef(null)

  useEffect(() => {
    bottomRef.current?.scrollIntoView({ behavior: 'smooth' })
  }, [messages, loading])

  const sendMessage = async (text) => {
    const question = text || input.trim()
    if (!question || loading) return

    setInput('')
    setMessages((prev) => [...prev, { role: 'user', content: question }])
    setLoading(true)

    try {
      const res = await fetch('/api/legal/ask', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ question, debate: debateMode }),
      })

      const data = await res.json()
      setMessages((prev) => [
        ...prev,
        {
          role: 'assistant',
          content: data.answer,
          sources: data.sources,
          panelAnswers: data.panelAnswers,
          debateMode,
        },
      ])
    } catch {
      setMessages((prev) => [
        ...prev,
        {
          role: 'assistant',
          content: 'I encountered an error processing your request. Please try again.',
          error: true,
        },
      ])
    } finally {
      setLoading(false)
    }
  }

  const handleKeyDown = (e) => {
    if (e.key === 'Enter' && !e.shiftKey) {
      e.preventDefault()
      sendMessage()
    }
  }

  return (
    <div className="chat-layout">
      {/* Sidebar */}
      <aside className="sidebar">
        <div className="sidebar-logo">
          <span className="sidebar-icon">⚖️</span>
          <span className="sidebar-title">Abogado AI</span>
        </div>
        <p className="sidebar-label">Common Questions</p>
        <ul className="suggestions">
          {SUGGESTED.map((s) => (
            <li key={s}>
              <button className="suggestion-btn" onClick={() => sendMessage(s)}>
                {s}
              </button>
            </li>
          ))}
        </ul>
        <div className="sidebar-footer">
          <p>📖 Based on the Civil Code of the Philippines</p>
          <p>⚠️ Informational use only</p>
        </div>
      </aside>

      {/* Main chat */}
      <main className="chat-main">
        <header className="chat-header">
          <div className="header-avatar">⚖️</div>
          <div>
            <div className="header-name">Abogado AI</div>
            <div className="header-status">
              <span className="status-dot" />
              Philippine Civil Law Specialist
            </div>
          </div>
        </header>

        <div className="messages-area">
          {messages.map((msg, i) => (
            <MessageBubble key={i} message={msg} />
          ))}
          {loading && <TypingIndicator />}
          <div ref={bottomRef} />
        </div>

        <div className="input-area">
          <div className="input-controls">
            <label className="debate-toggle" title="Run question through 4 AI models for a more thorough analysis">
              <input
                type="checkbox"
                checked={debateMode}
                onChange={(e) => setDebateMode(e.target.checked)}
                disabled={loading}
              />
              <span className="toggle-label">
                {debateMode ? '⚖️ Debate Mode ON' : '⚖️ Debate Mode'}
              </span>
            </label>
          </div>
          <div className="input-row">
            <textarea
              className="chat-input"
              rows={1}
              placeholder={debateMode ? 'Ask a question (4 AI models will debate)...' : 'Ask a civil law question...'}
              value={input}
              onChange={(e) => setInput(e.target.value)}
              onKeyDown={handleKeyDown}
              disabled={loading}
            />
            <button
              className="send-btn"
              onClick={() => sendMessage()}
              disabled={loading || !input.trim()}
              aria-label="Send message"
            >
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
                <line x1="22" y1="2" x2="11" y2="13" />
                <polygon points="22 2 15 22 11 13 2 9 22 2" />
              </svg>
            </button>
          </div>
        </div>
      </main>
    </div>
  )
}
