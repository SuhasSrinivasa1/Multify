# Portfolio display clarification
Base: v9.0.86 7acc93a1593109328dab685a8dc6c6c6fb7978f5. Runtime overlay: d02353f131ff9454316283ca919d355e1c5a260b.

- Remove the misleading blanket Portfolio shadow/paper warning. Display Alpha broker-backed holdings and positions as such; label proposed averaging, milestones, protection stages and simulated quantities as estimates with no broker order/fill.
- Replace generic Fixed ineligible badge with NOT ENTRY-ELIGIBLE and Working Range off-toggle wording with Auto-Buy OFF. Working Range live scan remains distinct from execution permission.
- Retain accurate research-only and simulated outcome disclosures in Candle, Daily Top Five, equity watch, news and institutional research. They are not broker-confirmed trades. No change to portfolio sizing/ladder logic, Fixed, Working Range, Forecast, AutoBuy, order endpoints, GTT, thresholds, or Beta read-only boundary.
- UI-only patch; no new APK/version requested in this turn. Physical-device display validation remains open.
