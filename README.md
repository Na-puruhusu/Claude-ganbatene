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

## 地形（Epic Terrain を同梱）

地形生成には [Epic-Terrain](https://github.com/wonderfulaichen/Epic-Terrain)（MIT License, Copyright (c) 2025 wonderfulaichen）の
1.20-1.20.4 版（コミット `08507bd`、配布元では「実験的」扱い）を同梱しています。

- 変更点: `data/minecraft/dimension/1.json` を除外しました。
- 変更点: 森林を減らすため、`condition/vegetation/v_vegetation.json` でバイオーム選択用の湿度を -0.25 しています（数値を 0 に近づけると森が増えます）。
- 変更点: なだらかにするため、地形とバイオームのノイズを横に2倍へ広げています（`xz_scale` を半分）。
- 変更点: 池やくぼみを減らすため、地表付近の洞窟と峡谷を抑えています。
- 変更点: 生成を軽くするため、地形を計算する横の間隔を2倍にしています（`size_horizontal` = 2）。
- ライセンス全文: `src/main/resources/META-INF/licenses/Epic-Terrain-LICENSE.txt`
- この Mod を入れると、通常のワールドタイプ「デフォルト」の地形が置き換わります。必ず新規ワールドで使ってください。
- 追加: 一部の地域に、切り立った尾根の山脈を足しています（`examplemod/worldgen/density_function/mountains.json`）。
- 高さは y=-64〜576 です。軽量化のため、y=90 より上の地形の高さを半分にしています。

## 遠景の描画（Distant Horizons を同梱）

[Distant Horizons](https://modrinth.com/mod/distanthorizons) 3.4.1（LGPL-3.0-only）の配布 jar を、改変せずに同梱しています。

- ソースコード: https://gitlab.com/distant-horizons-team/distant-horizons
- ライセンス全文: `META-INF/licenses/LGPL-3.0.txt` と `GPL-3.0.txt`
- Distant Horizons を別に `mods` へ入れないでください。

### 遠景の簡易生成（`FarTerrain.java`）

DH がチャンクを作って遠景を用意する代わりに、地形の式から高さを直接計算して渡します。

- 遠い区画は2〜4ブロック刻みで作ります(高さの計算は8ブロックおき)。近い区画は1ブロック刻み(高さは4ブロックおき)です。
- 地表の色はバイオームと傾斜から決め、森には簡単な形の木を置きます（実際の木の位置とは一致しません）。
- 村などの構造物、地表の洞穴は遠景に出ません。近づいて本物のチャンクができると置き換わります。
- 高さの式の定数は `noise_settings/overworld.json` と `depth.json` に合わせています。地形の高さを変えたら `surfaceHeight` も直してください。

## ビル街

平らでなだらかな土地に、320〜480ブロック四方のビル街が自動でできます。
中心は高層ビルとオフィス、周りはマンションと店、端は三角屋根の住宅です。横断歩道、街灯、街路樹、車、
公園、駐車場があります。建物は階と階段があり、家具はありません。
きれいな街と、ツタや苔におおわれた廃墟の街の両方が出ます。

- コード: `CityPlan.java`(場所)、`CityLayout.java`(平面図)、`CityBuilding.java`(建物)、`CityColumn.java`、`CityFeature.java`

- `/city` で一番近い街の座標を表示します(チートが有効なワールド)。
- 新しく生成される場所にだけできます。遠景にも表示します。
- 配置はワールドの種と地形の式で決まるので、`FarTerrain.java` と本物の地形が同じ街を作ります。

## 地形の立体感

- 丘と山の斜面に、沢と支尾根を刻んでいます(`CarveFunction.java`。深さは `DEPTH` と `DEPTH_SMALL`)。
- 岩場には横縞の地層と草の筋、斜面の沢沿いには土や砂利の筋、雪山にはまだら雪を入れています(`SurfaceMix.java`、近景と遠景で共通)。
- 地表の溶岩の池は出ないようにしています(`biome_modifier/no_surface_lava.json`)。

## 自作シェーダー

- `src/main/resources/shaderpack/` にあります。起動時に `shaderpacks/examplemod-atmosphere` へ書き出し、初回だけ自動で有効にします(`ShaderSetup.java`)。
- 太陽の光と影(影は近くの約120ブロックまで)、遠くほど青くかすむ空気、空と雲、水面の反射、草地の色むら(くすんだ緑〜枯れ草色)を描きます。
- 切り替えはビデオ設定のシェーダー画面からできます。`shaders.properties` に日本語のコメントを入れると読み込みに失敗します。
- ネザーとエンドは元の見た目のままです。
- 遠景の段差が縞模様にならないように、ワールドに入るたびに Distant Horizons の「草ブロックの側面」を草の色(AS_GRASS)にします。

## 足元の草

- 同梱した Better Foliage Renewed の草の絵を使い、0.1〜0.2ブロックほどの小さい草を散らして生やします。
- 形は4種類あり、場所ごとに使い分けます(`assets/examplemod/models/block/tuft_*.json`)。
- なだらかな地形の草の層にも、同じ草を同じ割合で表示します(`GrassTufts.java`)。

## 同梱しているmod

Distant Horizons、Embeddium、Oculus、Better Foliage Renewed を改変せずに同梱しています。
mods フォルダーに同じmodがあれば取り除いてください。ライセンスは `META-INF/licenses` にあります。

## チャンクの事前生成

| コマンド | 内容 |
|---|---|
| `/pregen start <半径>` | 今いる場所を中心に、半径(チャンク数、1〜256)の正方形を生成します |
| `/pregen speed <数>` | 同時に生成する数を手動で変更(1〜64) |
| `/pregen status` | 進み具合と残り時間の目安 |
| `/pregen stop` | 中止します |

開始から約10秒で同時に生成する数(8・16・32・48)を測定し、速くて重くなりすぎない値に固定します。後から `/pregen speed <1〜64>` で変更できます。
半径32で4,225チャンクです。中止やゲーム終了の後は、同じ場所で同じコマンドを打つと、生成済みの分は速く通過します。

## サーバー側の軽量化

- ランダムティックを止めます(作物や木が育たず、切った木の葉も消えません)
- ヤギとウサギの自然な湧きを1割にします
- 96ブロックより遠い生き物は、10ティックに1回だけ動かします(照準の先、戦闘中、被弾直後は通常どおり)
- シェーダーは生き物の影を描きません(自分の影は残ります)

`config/examplemod-common.toml` で変えられます。ランダムティックを戻すには `stopRandomTicks=false` にして `/gamerule randomTickSpeed 3`。`/lighten` で効き具合が出ます。

## 地表の層ブロック

草・土・砂・赤い砂を8段階の厚さに分けた層ブロックを、地形生成時に段差へ敷いて地面をならします
（`SmoothSurfaceFeature.java`）。雪原では雪の厚さでならします。崖、水辺、木のある場所は変えません。花と草は消してならします。

## 自動テスト

- 専用サーバーは Oculus が読み込めないため、この jar のままでは使えません(サーバーの検査では外しています)。
- `screenshot.yml` はゲーム画面を起動してスクリーンショットを撮ります(ソフトウェア描画なので遅い)。

- push のたびに jar を作り、サーバーを起動して確認します。jar はビルド直後に保存します。
- 水と高さの分布の検査は、地形に関わるファイルを変えたときだけ走ります。
