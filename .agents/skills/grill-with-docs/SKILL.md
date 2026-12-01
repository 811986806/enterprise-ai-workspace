---
name: grill-with-docs
description: Clarify a design against the project code and prepare glossary and architecture decision record updates for review.
---

# Grill with Docs

Read the repository root's `AGENTS.md`, then read [Grilling](../grilling/SKILL.md) and [Domain Modeling](../domain-modeling/SKILL.md).

1. Use read-only exploration to check the code and existing documentation. Ask decision questions in rounds and include a recommendation for each question.
2. When terms or decisions are settled, capture candidate glossary entries and qualifying architecture decision records (ADRs) in the conversation.
3. Show the proposed entries, decisions and target paths for approval. Once the user explicitly approves those edits, write the agreed documentation. Confirming a design choice authorizes the documentation edit only if the user also approves that edit.

Based on [Matt Pocock's Grill with Docs](https://github.com/mattpocock/skills/blob/fe3b143d813e0d9f0b22531e4e4c5f239745d643/skills/engineering/grill-with-docs/SKILL.md), adapted to this project's approval workflow.
