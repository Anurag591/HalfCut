# Half Cut (Android)

Pick items, swipe a line across each one to cut it, then weigh both halves on digital scales.

## Build
Open this folder in Android Studio (Koala+) and press Run, or:

    echo "sdk.dir=/path/to/Android/Sdk" > local.properties
    gradle assembleDebug      # APK (Gradle 8.7+; Android Studio also generates a wrapper): app/build/outputs/apk/debug/app-debug.apk

## How it scores
Each half's weight = item weight x (its polygon area / whole area), so density is uniform.
Difference as % of the whole item: <=2% = 3 stars, <=5% = 2, <=10% = 1, otherwise 0.
Each round the item's true weight is randomised +/-10% so the numbers differ every time.
