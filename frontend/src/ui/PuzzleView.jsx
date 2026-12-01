function parseContent(content) {
  try {
    return JSON.parse(content);
  } catch {
    return null;
  }
}

function focusAnswer() {
  document.getElementById('answer')?.focus();
}

function GridPuzzle({ size, cells }) {
  return (
    <div>
      <p className="puzzle-instruction">Boş hücreye hangi sayı gelmeli?</p>
      <div
        className="puzzle-grid"
        style={{ gridTemplateColumns: `repeat(${size}, 1fr)` }}
        role="grid"
        aria-label="Bulmaca ızgarası"
      >
        {cells.map((value, i) =>
          value === null ? (
            <button
              key={i}
              id={`grid-cell-${i}`}
              type="button"
              className="puzzle-cell puzzle-cell-empty"
              onClick={focusAnswer}
              aria-label="Boş hücre, cevabı aşağıya yazın"
            >
              ?
            </button>
          ) : (
            <div key={i} id={`grid-cell-${i}`} className="puzzle-cell" role="gridcell">
              {value}
            </div>
          )
        )}
      </div>
    </div>
  );
}

function MatchPuzzle({ pairs }) {
  return (
    <div>
      <p className="puzzle-instruction">Eşleşmeyi tamamlayın: “?” yerine ne gelmeli?</p>
      <ul className="puzzle-match">
        {pairs.map(([left, right], i) => (
          <li key={i} id={`match-row-${i}`} className="puzzle-match-row">
            <span className="puzzle-match-item">{left}</span>
            <span className="puzzle-match-arrow" aria-hidden="true">→</span>
            {right === '?' ? (
              <button
                id={`match-target-${i}`}
                type="button"
                className="puzzle-match-item puzzle-cell-empty"
                onClick={focusAnswer}
                aria-label="Boş eşleşme, cevabı aşağıya yazın"
              >
                ?
              </button>
            ) : (
              <span className="puzzle-match-item">{right}</span>
            )}
          </li>
        ))}
      </ul>
    </div>
  );
}

function PuzzleView({ content }) {
  const puzzle = parseContent(content);

  if (puzzle?.type === 'grid') {
    return <GridPuzzle size={puzzle.size} cells={puzzle.cells} />;
  }
  if (puzzle?.type === 'match') {
    return <MatchPuzzle pairs={puzzle.pairs} />;
  }
  // Bilinmeyen tip veya bozuk JSON: eskisi gibi düz metin göster
  return <h2 className="task-content">{content}</h2>;
}

export default PuzzleView;