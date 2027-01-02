# Offer screen fixtures

One file per screen. Each file is the visible text of the screen in reading order,
exactly as the driver's handset produced it; nothing is cleaned up, because the
noise (rider ratings, balances, promo banners, bonus counters) is part of what the
reader has to survive.

`OfferScreenFixtureCatalog` pairs each file with the fields the reader must
extract and the verdict the driver must see, and `OfferScreenRegressionTest`
compares the two. Files whose name starts with `edge-` are built on the same
layouts to cover a case the real screenshots did not hit; the catalog marks them
`CONSTRUCTED_EDGE` so they are never mistaken for evidence of a real screen.

Adding a case:

1. Drop the screen text in a new `.txt` file here (UTF-8, one line per visible row).
2. Add an `OfferScreenFixture` entry with its expected offers and verdicts.
3. Expected numbers are hand arithmetic on the card: fuel 1.5 EGP/km, no
   maintenance, 8% on the DiDi family when the card does not print a commission,
   Uber's displayed fare taken as the payout, no empty return leg. The context is
   `OfferFixtureContext.standard`.
4. Run `OfferScreenRegressionTest`; a mismatch names the fixture and the field.
