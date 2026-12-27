# Na-puruhusu-1.20.1-forge47.4.28

Minecraft **1.20.1** / **Forge 47.4.28** の Mod 開発用ひな型です。
GitHub Actions で自動ビルドされ、成果物の jar が Artifacts からダウンロードできます。

## 使い方（最短）

```bash
# 0. JDK 17 と Gradle 8.1.1 を用意（Forge 1.20.1 は Java 17 が必要）
#    初回のみ、Gradle Wrapper を生成（gradlew が無い場合）:
#    gradle wrapper --gradle-version 8.1.1
# 1. JDK 17 を用意
# 2. IDE 用の起動構成を生成（IntelliJ の場合）
./gradlew genIntellijRuns        # Eclipse は genEclipseRuns

# 3. 動作確認
./gradlew runClient              # クライアント起動
./gradlew runServer              # サーバー起動

# 4. jar をビルド → build/libs/ に出力
./gradlew build
```

## Mod 名を変えるとき

1. `gradle.properties` の `mod_id` / `mod_name` / `mod_group_id` などを書き換える
2. `src/main/java/com/example/examplemod/ExampleMod.java` の `MODID` と
   パッケージ名を合わせて変更する
3. `settings.gradle` の `rootProject.name` を `mod_id` と合わせる

## 自動ビルド（GitHub Actions）

`.github/workflows/build.yml` が以下のタイミングで動きます。

- `push` / `pull_request`（全ブランチ）
- Actions タブから手動実行（`workflow_dispatch`）

ビルド成功後、実行ページの **Artifacts → `mod-jar`** から jar を取得できます。

## ディレクトリ構成

```
.
├── build.gradle                 # Forge / ForgeGradle 設定
├── gradle.properties            # Mod 情報・バージョン（ここを編集）
├── settings.gradle
├── gradlew / gradlew.bat        # Gradle Wrapper（`gradle wrapper` で生成。未生成ならこの行は無い）
├── src/main/java/...            # Mod のソースコード
├── src/main/resources/
│   ├── META-INF/mods.toml       # Mod メタ情報（gradle.properties から展開）
│   └── pack.mcmeta
└── .github/workflows/build.yml  # 自動ビルド
```

## 注意

- Forge 1.20.1 は **Java 17** でビルドします。
- 初回ビルドは Forge / Minecraft の依存のダウンロードで時間がかかります。
- `run/` 以下はゲームの実行データなので Git 管理しません（`.gitignore` 済み）。

## 地形「戦場地形（平野と山地）」

ワールド作成 → 「ワールド」タブ → ワールドタイプで「戦場地形（平野と山地）」を選びます。
高さは y=-64〜448。数値の調整は `tools/gen_terrain.py` の「調整値」で行います。
再生成: `python3 tools/gen_terrain.py src/main/resources/data/examplemod/worldgen/noise_settings/war_terrain.json`
