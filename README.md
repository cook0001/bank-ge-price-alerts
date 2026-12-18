# Bank GE Price Alerts

A RuneLite plugin that tracks live Old School RuneScape Wiki Grand Exchange prices and 24-hour movements across your bank, monitors active Grand Exchange offers for undercuts, lets you set custom price and percentage alerts on any tradeable item, highlights triggered targets and big movers inside your open bank, and sends optional chat and desktop notifications.

## Features

### Custom Price & Percentage Alerts (Alerts and Watch tabs)

- Search any tradeable OSRS item, click `+ Alert` on a mover or GE offer, or right-click any tradeable item or placeholder in your open bank and select `Set GE alert`.
- Set `Sell Above (>=)` or `Buy Below (<=)` targets using exact GP or shorthand (`680k`, `1.5m`, `2.2b`), or `24h Up %` / `24h Down %` percentage move rules against the Wiki 24-hour average (fresh quotes only).
- Choose the alert evaluation basis: Wiki Mid, Instant Sell / Buy (low for sell, high for buy), or Top Offer (High / Low).
- Configure optional Only when banked gating, One-shot auto-pause after the first notification, tiered multi-rule alerts per item, `All` / `Hit` filters, two-step Clear, and Snooze / Pause controls.
- Inspect an on-demand 24h / 7d / 30d price trend sparkline with a live target reference line and 2% GE tax net-proceeds breakdown on the Watch tab.

### Automatic 24h Bank Movers (Movers tab)

- Tracks total tradeable Bank GE value, 24-hour net GP and percentage change, and qualifying gainers/losers across owned stacks (excluding empty bank placeholders).
- Filters out thinly traded and stale-quote items from the Movers list using your configured max quote age while noting any stale or low-volume contribution to the 24-hour total.
- Sort by GP Impact, % Change, Stack Value, or Name, filter by All / Gainers / Losers, and click any item name to copy it for bank search.
- Persists compact per-account bank and placeholder snapshots locally so movers and alerts remain available across relogs before you reopen your bank.

### Active GE Offer Monitor (GE Offers tab)

- Tracks live Grand Exchange slots and compares `SELL` offers against Wiki instant buy (`high`) and `BUY` offers against Wiki instant sell (`low`) to flag `UNDERCUT` or `OUTBID` listings, remaining fill progress, and post-tax net sell proceeds.
- Optional config toggle sends chat and desktop notifications when an active offer is undercut or outbid, ignoring stale Wiki quotes past your configured quote age threshold.

### In-Bank Highlights, 2% Tax & Hover Tooltips

- Draws customizable color-coded borders and bottom-right badges (`SELL`, `BUY`, `+8%`, `-6%`) directly on owned items inside your open bank, with triggered alerts taking priority over mover highlights.
- Differentiates empty bank placeholders: `SELL` and mover highlights are never drawn on placeholders, while triggered `BUY` alerts can optionally mark empty placeholders with a dashed border for restocking.
- Hovering a highlighted item in the bank displays a RuneLite tooltip with live Wiki Instant Buy / Instant Sell spread, post-tax net sell and flip margin (2% GE tax with 5M cap and exemptions), 24h move, stack delta, and active target details.

### Ironman Awareness

- Detects Ironman, Hardcore, Ultimate, and Group Ironman modes and displays Grand Exchange prices as reference values alongside High Alch values.

## Data Source

Live prices, 24-hour averages, and on-demand sparkline history are fetched from the [OSRS Wiki Real-Time Prices API](https://prices.runescape.wiki/) (`/api/v1/osrs/latest`, `/api/v1/osrs/24h`, and `/api/v1/osrs/timeseries`) with a 5-30 minute polling interval and a 60-second cooldown on manual refreshes.

## Configuration

- Polling & Notifications: Refresh interval (5-30 min), in-game chat alerts, RuneLite desktop notification, per-alert cooldown (5-1440 min), and alert price basis.
- Bank Movers: Minimum 24-hour percentage move, minimum stack GP value, minimum 24-hour GE trade volume, and maximum quote age (hours).
- Bank Highlights: Independent toggles for triggered alerts, 24h movers, dashed `BUY` placeholder markers, bank hover tooltips, and customizable border/badge colors.
- GE Offers: Optional chat and desktop notifications when an active GE offer is undercut or outbid.

## Support

Optional support is welcome via [GitHub Sponsors](https://github.com/sponsors/cook0001) or [Ko-fi](https://ko-fi.com/patchcraft).

## License

BSD 2-Clause License. See [LICENSE](LICENSE).
