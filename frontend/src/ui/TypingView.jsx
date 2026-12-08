// Klavye testi: her oturumda aynı sabit metin (task.content). Cevap TaskView'deki kutuya yazılır;
// metinle tam eşleşmese de gönderilebilir (doğruluk backend'de birebir eşleşmeyle belirlenir).
function TypingView({ text }) {
  return (
    <div className="typing">
      <p className="puzzle-instruction">Aşağıdaki metni yazınız:</p>
      <p className="typing-text" lang="tr">{text}</p>
    </div>
  );
}

export default TypingView;
