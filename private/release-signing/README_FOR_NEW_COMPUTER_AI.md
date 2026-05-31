# BBK Android release signing transfer

This folder documents the local release signing material for the BBK Computer Android app.

Copy or unzip `bbk-release-signing-transfer-YYYYMMDD.zip` at the repository root so the files keep this exact relative layout:

```text
private/release-signing/keystore.properties
private/release-signing/bbk-release.jks
```

`keystore.properties.example` is tracked only as a placeholder. The real `keystore.properties` and `bbk-release.jks` are private local files and must not be committed.

Gradle reads the signing config from `app/build.gradle`:

```text
private/release-signing/keystore.properties
```

The properties file points to:

```text
storeFile=private/release-signing/bbk-release.jks
keyAlias=bbk-release
```

Build the signed release APK from the repository root with:

```bash
JAVA_HOME='/Applications/Android Studio.app/Contents/jbr/Contents/Home' ./gradlew assembleRelease
```

Output:

```text
app/build/outputs/apk/release/app-release.apk
```

Keep `keystore.properties` and `bbk-release.jks` private. Do not commit the real signing files to git.
