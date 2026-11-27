# Bank GE Price Alerts

A RuneLite plugin that tracks live Old School RuneScape Wiki Grand Exchange prices and 24-hour price movements across your bank, lets you set custom **Sell Above** and **Buy Below** target alerts on any tradeable item, highlights triggered targets and big movers inside your open bank, and sends optional chat and desktop notifications.

## Features

- **Custom Buy/Sell Price Alerts (`Alerts` & `Watch` tabs):**
  - Search any tradeable OSRS item and set `Sell Above (>=)` or `Buy Below (<=)` targets using exact GP or shorthand (`680k`, `1.5m`, `2.2b`) or quick `-10%`, `-5%`, `+5%`, `+10%` buttons.
  - Optional **Only when banked** gate so sell alerts only fire while you actually hold the item.
  - Configurable alert cooldown and one-click **Snooze** / **Pause** controls to avoid notification spam.
- **Automatic 24h Bank Movers (`Movers` tab):**
  - Tracks total tradeable Bank GE value, 24-hour net GP and percentage change, and qualifying gainers/losers.
  - Sort by **GP Impact**, **% Change**, **Stack Value**, or **Name**, filter by All / Gainers / Losers, and click any item name to copy it for bank search or `+ Alert` to create a rule.
  - Persists a compact per-account bank snapshot locally so movers and alerts remain available after relogging before you reopen your bank.
- **In-Bank Highlights Overlay:**
  - Draws customizable color-coded borders and bottom-right badges (`SELL`, `BUY`, `+8%`, `-6%`) directly on matching items inside your open bank. Triggered alerts take visual priority over mover highlights.
- **Ironman Awareness:**
  - Detects Ironman, Hardcore, Ultimate, and Group Ironman modes and displays Grand Exchange prices as reference values alongside High Alch values.

## Data Source

Live prices and 24-hour averages are fetched from the [OSRS Wiki Real-Time Prices API](https://prices.runescape.wiki/) (`/api/v1/osrs/latest` and `/api/v1/osrs/24h`) at a minimum 5-minute interval (configurable from 5 to 30 minutes) with a 60-second cooldown on manual refreshes.

## Configuration

- **Polling & Notifications:** Refresh interval (5–30 min), in-game chat alerts, RuneLite desktop notification, and per-alert cooldown (5–1440 min).
- **Bank Movers:** Minimum 24-hour percentage move, minimum stack GP value, and minimum 24-hour GE trade volume.
- **Bank Highlights:** Independent toggles and border/badge colors for triggered Sell/Buy alerts and positive/negative 24h movers.

## License

BSD 2-Clause License. See [LICENSE](LICENSE).
