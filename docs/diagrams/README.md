# Diagram sources

- `*.dot`: Graphviz sources for the diagrams in `docs/images/`.
  Regenerate: `dot -Tpng -Gdpi=150 orchestration.dot -o ../images/diagram-orchestration.png`
- `render_terminal.py`: renders a terminal transcript (text file) into a terminal-style PNG (needs Pillow).
  Usage: `python render_terminal.py demo.txt out.png "window title" 150`
