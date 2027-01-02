# Install GEO-NET on iPhone (iOS 16+)

## A. Free Apple ID (unsigned IPA)
1. Download GEO-NET-unsigned.ipa from the GitHub release.
2. Open it with Sideloadly or AltStore, which signs it with your Apple ID and installs it.
3. Turn on Developer Mode if the iPhone asks. Refresh every 7 days.

## B. Apple Developer Program (signed, install link)
1. Register the iPhone's UDID, then create a Distribution certificate (.p12), an App ID and an Ad Hoc profile.
2. In GitHub repository secrets add IOS_P12_BASE64, IOS_P12_PASSWORD and IOS_PROFILE_BASE64.
3. Add the repository variable IOS_BUNDLE_ID if your App ID is not bb.geo.net.app.
4. Run "Build all", then open the link in the release notes in Safari.
The repository must be public for the link to download the files.
