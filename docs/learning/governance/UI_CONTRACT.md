# UI and navigation contract

Source: ui/screens/FixedLiteApp.kt (LitePage and toolbar), DailyTopFiveScreen.kt, EquityResearchScreens.kt, InstitutionalResearchScreen.kt, PortfolioIntelligenceScreen.kt.

| Route | Label / scope |
|---|---|
| FIXED | Fixed; 15-minute strategy |
| WORKING_RANGE | Working Range pilot |
| MANUAL | Manual trade (existing MIS route; not new permission) |
| LARGE_CAP | Equity watch |
| SIX_MONTH_LOW | Historical lows; 3M/6M |
| INSTITUTIONAL | Market intelligence; institutional/news |
| PORTFOLIO | Portfolio |
| AVERAGES | Performance, retained in Research |
| DAILY_TOP_FIVE | Star next to Settings; immutable morning research |
| SETTINGS | Accounts and controls |
| RESEARCH | Research tools |

Top bar star -> Daily Top 5, gear -> Settings, refresh follows current page behaviour. Preserve dedicated Fixed performance, research sections and back navigation. Daily Top Five displays lock/source coverage, actual results after verified OHLC, unfilled slots and research-only label. No forced recommendations, no auto-execution via a display button. Preserve meaningful loading/error/cooldown states.

Device acceptance checklist: target phone screenshot at standard and large font, dark/light, long symbol/headline, rotation, scroll stability, TalkBack labels, disabled controls, alignment and tap targets. Source layout is verified, not device screenshots or measured frame performance. No UI changes by this PR.
