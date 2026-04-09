import { useState } from 'react'
import ReactMarkdown from 'react-markdown'

export default function MessageBubble({ message }) {
  const isUser = message.role === 'user'
  const [showPanel, setShowPanel] = useState(false)

  return (
    <div className={`message-row ${isUser ? 'user-row' : 'assistant-row'}`}>
      {!isUser && (
        <div className="avatar assistant-avatar" aria-hidden="true">⚖️</div>
      )}

      <div className={`bubble ${isUser ? 'user-bubble' : 'assistant-bubble'} ${message.error ? 'error-bubble' : ''}`}>
        {message.debateMode && (
          <div className="debate-badge">⚖️ Multi-Model Debate</div>
        )}

        <ReactMarkdown>{message.content}</ReactMarkdown>

        {message.panelAnswers && (
          <div className="panel-section">
            <button
              className="panel-toggle-btn"
              onClick={() => setShowPanel(!showPanel)}
            >
              {showPanel ? '▲ Hide Panel Analyses' : '▼ Show Panel Analyses (4 models)'}
            </button>
            {showPanel && (
              <div className="panel-answers">
                {Object.entries(message.panelAnswers).map(([model, answer]) => (
                  <div key={model} className="panel-item">
                    <div className="panel-model-name">{model}</div>
                    <div className="panel-model-answer">
                      <ReactMarkdown>{answer}</ReactMarkdown>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>
        )}

        {message.sources && message.sources.length > 0 && (
          <div className="sources">
            <span className="sources-label">📄 Source:</span>{' '}
            {message.sources.join(', ')}
          </div>
        )}
      </div>

      {isUser && (
        <div className="avatar user-avatar" aria-hidden="true">👤</div>
      )}
    </div>
  )
}
