export default function TypingIndicator() {
  return (
    <div className="message-row assistant-row">
      <div className="avatar assistant-avatar" aria-hidden="true">⚖️</div>
      <div className="bubble assistant-bubble typing-bubble" aria-label="Abogado AI is thinking">
        <span className="dot" />
        <span className="dot" />
        <span className="dot" />
      </div>
    </div>
  )
}
