# Bank GE Price Alerts

A RuneLite plugin that tracks live Old School RuneScape Wiki Grand Exchange prices and 24-hour price movements across your bank, lets you set custom **Sell Above** and **Buy Below** target alerts on any tradeable item, highlights triggered targets and big movers inside your open bank, and sends optional chat and desktop notifications.

## Features

- **Custom Buy/Sell Price Alerts (`Alerts` & `Watch` tabs):**
  - Search any tradeable OSRS item, click `+ Alert` on a bank mover, or right-click any tradeable item (or placeholder) directly in your open bank and select **Set GE alert**.
  - Set `Sell Above (>=)` or `Buy Below (<=)` targets using exact GP or shorthand (`680k`, `1.5m`, `2.2b`) or quick `-10%`, `-5%`, `+5%`, `+10%` buttons.
  - Choose alert evaluation basis: **Wiki Mid**, **Instant Sell / Buy** (low for sell, high for buy), or **Top Offer (High / Low)**.
  - Optional **Only when banked** gate (ignores empty bank placeholders), `All` / `Triggered` filter pills, two-step **Clear**, and per-alert **Snooze** / **Pause** controls.
- **Automatic 24h Bank Movers (`Movers` tab):**
  - Tracks total tradeable Bank GE value, 24-hour net GP and percentage change, and qualifying gainers/losers across actual owned stacks (excluding empty bank placeholders).
  - Filters out thinly traded and stale-quote items (configurable max quote age in hours) so inactive items do not create noisy mover spikes.
  - Sort by **GP Impact**, **% Change**, **Stack Value**, or **Name**, filter by All / Gainers / Losers, and click any item name to copy it for bank search.
  - Persists compact per-account bank and placeholder snapshots locally so movers and alerts remain available after relogging before you reopen your bank.
- **In-Bank Highlights & Hover Tooltips:**
  - Draws customizable color-coded borders and bottom-right badges (`SELL`, `BUY`, `+8%`, `-6%`) directly on owned items inside your open bank, with triggered alerts taking priority over mover highlights.
  - Differentiates empty bank placeholders: `SELL` and mover highlights are never drawn on placeholders, while triggered `BUY` alerts can optionally mark empty placeholders with a distinct dashed border for restocking.
  - Hovering a highlighted item in the bank displays a compact RuneLite tooltip with live Wiki Instant Buy / Instant Sell spread, 24h move, stack delta, and active target details.
- **Ironman Awareness:**
  - Detects Ironman, Hardcore, Ultimate, and Group Ironman modes and displays Grand Exchange prices as reference values alongside High Alch values.

## Data Source

Live prices and 24-hour averages are fetched from the [OSRS Wiki Real-Time Prices API](https://prices.runescape.wiki/) (`/api/v1/osrs/latest` and `/api/v1/osrs/24h`) at a minimum 5-minute interval (configurable from 5 to 30 minutes) with a 60-second cooldown on manual refreshes.

## Configuration

- **Polling & Notifications:** Refresh interval (5–30 min), in-game chat alerts, RuneLite desktop notification, per-alert cooldown (5–1440 min), and alert price basis.
- **Bank Movers:** Minimum 24-hour percentage move, minimum stack GP value, minimum 24-hour GE trade volume, and maximum quote age (hours).
- **Bank Highlights:** Independent toggles for triggered alerts, 24h movers, dashed `BUY` placeholder markers, bank hover tooltips, and customizable border/badge colors.

## License

BSD 2-Clause License. See [LICENSE](LICENSE).
