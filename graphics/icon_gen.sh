#!/bin/bash
# Package the official Matrix glyph from https://matrix.org/branding/icons/matrix-icon.svg
set -eu
cd "$(dirname "$0")"
desktop=../res/src/commonMain/composeResources
android=../androidApp/src/main/res
glyph() {
    sed -n '/<path/,/<\/svg>/p' matrix-icon.svg | sed '/<\/svg>/d'
}
{
    echo '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 800 800" width="48" height="48">'
    echo '<rect width="800" height="800" rx="170" fill="#171717"/>'
    echo '<g transform="translate(140 140)" fill="white">'
    glyph
    echo '</g></svg>'
} > ic_launcher.svg
{
    echo '<svg xmlns="http://www.w3.org/2000/svg" viewBox="-364 -364 1248 1248" width="108" height="108" fill="white">'
    glyph
    echo '</svg>'
} > ic_launcher_foreground.svg
{
    echo '<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp" android:viewportWidth="520" android:viewportHeight="520">'
    glyph | sed 's/<path d=/<path android:fillColor="#ffffff" android:pathData=/'
    echo '</vector>'
} > ../composeApp/src/androidMain/res/drawable/ic_notification.xml
for spec in mdpi:2 hdpi:3 xhdpi:4 xxhdpi:6 xxxhdpi:8; do
    density=${spec%:*}
    scale=${spec#*:}
    inkscape "$PWD/ic_launcher.svg" -w $((24*scale)) -o "$PWD/$desktop/drawable-$density/ic_launcher.png"
    inkscape "$PWD/ic_launcher_foreground.svg" -w $((54*scale)) -o "$PWD/$android/mipmap-$density/ic_launcher_foreground.png"
done
inkscape "$PWD/ic_launcher.svg" -w 512 -o "$PWD/../metadata/en-US/images/icon.png"
convert ../metadata/en-US/images/icon.png -resize 256x256 ic_launcher.ico
