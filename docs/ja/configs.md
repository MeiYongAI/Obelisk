# 戦闘設定ライブラリ

`.obelisk.json` を 1 つダウンロードし、**設定 → 戦闘 → 戦闘設定 → インポート** で開きます。世界、装備、スキル、消耗品を確認して **適用** をタップします。初期設定では毎ラウンド **オート** を押します。戦闘設定で **顔の検出で自動戦闘を開始** を有効にすることもできます。

## JPX の初期設定

JPX 2026.11.11 の初期設定のうち、ルールが入っているのは 4 件です。残り 7 枠は空です。杖は魔法ダメージに応じて属性を選ぶため、装備と使用可能な魔法を確認してください。

| ダウンロード | ルール数 | 用途 |
| --- | ---: | --- |
| [JPX 片手・汎用](https://meiyongai.github.io/Obelisk/ja/downloads/jpx-1h.obelisk.json) | 32 | 通常世界と異世界 |
| [JPX 片手・塔](https://meiyongai.github.io/Obelisk/ja/downloads/jpx-1h-tower.obelisk.json) | 32 | 異世界の塔 |
| [JPX 両手・汎用](https://meiyongai.github.io/Obelisk/ja/downloads/jpx-2h.obelisk.json) | 45 | 通常世界と異世界 |
| [JPX 杖・汎用](https://meiyongai.github.io/Obelisk/ja/downloads/jpx-staff.obelisk.json) | 34 | 通常世界と異世界 |

## 両手武器の設定

| ダウンロード | ルール数 | 用途 |
| --- | ---: | --- |
| [両手メイス・汎用（JPX）](https://meiyongai.github.io/Obelisk/ja/downloads/jpx-2h-mace.obelisk.json) | 107 | 通常世界と異世界。敵の防具貫通の累積数に応じて Rending Blow と Great Cleave を使い分けます。 |
| [異世界両手・グラインドフェスト](https://meiyongai.github.io/Obelisk/ja/downloads/isekai-2h-grindfest.obelisk.json) | 43 | グラインドフェスト。レベルに応じて補給し、敵の状態に合わせてスキルを選択 |

## 変換について

すべて編集可能なネイティブルールで、JPX のスクリプトは実行しません。対象選択と行動の統合や条件分岐の分割により、ルール数は元の行数と異なります。オフラインで検証したのは一部の場面です。装備や効果、記録されたターンによって判断が変わるため、慣れた戦闘でお試しください。

[戦闘設定を作成する](battle.md) · [AI Skill](ai-guide.md)
