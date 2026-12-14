# 戦闘設定ライブラリ

`.obelisk.json` を 1 つダウンロードし、**設定 → 戦闘 → 戦闘設定 → インポート** で開きます。世界、装備、スキル、消耗品を確認して **適用** をタップします。各ラウンドで **オート** を手動で開始してください。

## JPX の初期設定

JPX 2026.11.11 の初期設定のうち、ルールが入っているのは 4 件です。残り 7 枠は空です。杖は魔法ダメージに応じて属性を選ぶため、装備と使用可能な魔法を確認してください。

| ダウンロード | ルール数 | 用途 |
| --- | ---: | --- |
| [JPX 片手・汎用](https://meiyongai.github.io/Obelisk/ja/downloads/jpx-1h.obelisk.json) | 32 | 通常世界と異世界 |
| [JPX 片手・塔](https://meiyongai.github.io/Obelisk/ja/downloads/jpx-1h-tower.obelisk.json) | 32 | 異世界の塔 |
| [JPX 両手・汎用](https://meiyongai.github.io/Obelisk/ja/downloads/jpx-2h.obelisk.json) | 45 | 通常世界と異世界 |
| [JPX 杖・汎用](https://meiyongai.github.io/Obelisk/ja/downloads/jpx-staff.obelisk.json) | 34 | 通常世界と異世界 |

## 異世界の両手設定

| ダウンロード | ルール数 | 用途 |
| --- | ---: | --- |
| [異世界両手 1.9・手動判断](https://meiyongai.github.io/Obelisk/ja/downloads/isekai-2h-1.9-manual.obelisk.json) | 86 | 塔・アイテム界、緊急時は手動に切り替え |
| [異世界両手 1.9・自動回復](https://meiyongai.github.io/Obelisk/ja/downloads/isekai-2h-1.9-auto.obelisk.json) | 86 | 塔・アイテム界、緊急時に追加の回復を試行 |
| [異世界両手・グラインドフェスト](https://meiyongai.github.io/Obelisk/ja/downloads/isekai-2h-grindfest.obelisk.json) | 43 | グラインドフェスト。レベルに応じて補給し、敵の状態に合わせてスキルを選択 |

### 1.9 の選び方

初めは **手動判断** をおすすめします。HP が危険な水準で回復できない場合に停止します。**自動回復** は条件に応じて追加の巻物や霊薬を使います。保護が不十分な場合は停止します。どちらも通常の補給でアイテムを消費します。

レベル差に応じて 5 段階の戦略を使い分けます。共通設定の `autoRecovery` は緊急時の補給を制御し、`tier = 0` は自動選択を意味します。塔とアイテム界は共通です。グラインドフェストは別途インポートして紐付けてください。

## 変換について

すべて編集可能なネイティブルールで、JPX のスクリプトは実行しません。対象選択と行動の統合や条件分岐の分割により、ルール数は元の行数と異なります。オフラインで検証したのは一部の場面です。装備や効果、記録されたターンによって判断が変わるため、慣れた戦闘でお試しください。

[戦闘設定を作成する](battle.md) · [AI Skill](ai-guide.md)
