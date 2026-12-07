# Stable grammar tree and sequential lesson navigation

User-directed design: show the roadmap as an indented tree with visible +/- controls and branch guides; keep French titles above smaller Persian translations. Each visible node owns a stable lazy-list key, replacing chapter-sized nested items. Hoist expansion IDs so descendant state survives parent collapse and lesson navigation. Do not animate or automatically scroll expanded content.

Use the existing index order for lesson neighbours, including chapter boundaries. At the end of each lesson, show vertically stacked previous/next buttons with destination titles, omitting unavailable boundaries. Sibling navigation replaces the current lesson in the existing back stack; related links keep their existing behaviour.

Plan: test row visibility/stable keys and neighbouring lessons/boundaries; implement the tree and footer; run the full project gate and verify expansion, navigation and back behaviour on fr_test. No unrelated changes or commits.
