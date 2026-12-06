# Half Cut (Android)

Pick items, swipe a line across each one to cut it, then weigh both halves on digital scales.

## Build
Open this folder in Android Studio (Koala+) and press Run, or:

    echo "sdk.dir=/path/to/Android/Sdk" > local.properties
    gradle assembleDebug      # APK (Gradle 8.7+; Android Studio also generates a wrapper): app/build/outputs/apk/debug/app-debug.apk

## Items
30 items, 10 per difficulty, sorted by shape:
- Easy: two or more mirror lines.
- Medium: one mirror line, or a simple lopsided shape.
- Hard: no mirror line, with limbs, holes or very uneven thickness.

Medium and Hard items turn up at a random angle, sometimes mirrored, every round. Easy items stay upright.

Hard is locked. A rewarded ad unlocks one Hard item for one round; the one-time purchase unlocks them all.
Ads and billing are test stubs (Monetization.kt).

Outlines are in Items.kt (irregular ones are built with Shapes.kt); the artwork is all code, in Art.kt.

## How it scores
Each half's weight = item weight x (its polygon area / whole area), so density is uniform.
Difference as % of the whole item: <=2% = 3 stars, <=5% = 2, <=10% = 1, otherwise 0.
Each round the item's true weight is randomised +/-10% so the numbers differ every time.
