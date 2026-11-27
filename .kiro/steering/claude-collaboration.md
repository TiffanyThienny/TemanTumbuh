---
inclusion: always
---

# Claude Code collaboration

Claude Code also works in this repository. Work shared between Claude Code and Kiro follows this protocol (single source; do not copy its rules):

#[[file:.collaboration/HANDOFF_PROTOCOL.md]]

Before editing, check `.collaboration/TASK_BOARD.md` and never edit files claimed by an `IN_PROGRESS` task. Kiro agents cannot invoke Claude Code subagents: write a handoff in `.collaboration/handoffs/` and tell the human to say "pick up TT-NNN" in Claude Code.
