---
name: obelisk-battle-config
description: Obelisk Android 版で使う HentaiVerse 自動戦闘設定（.obelisk.json）の作成、編集、説明、検査を行う。戦い方、回復の基準、行動順、対象の選び方をキャンバスで扱える obelisk-battle-program 形式に変換する。
---

# Obelisk の戦闘設定を作る

[形式](format.md)と[入門例](../../skills/obelisk-battle-config/assets/starter.obelisk.json)を読む。ユーザーのエクスポートまたは例を基に、指定のないルール、グループ、有効状態、順序を維持する。扱うのはデータファイルのみ。ゲームへの接続やログイン情報は不要。

## 1 ターンの判断を組み立てる

1. 世界、戦闘スタイル、戦闘の種類、使える資源を読み取る。境界値を含むか、回復できないときに攻撃するか待つかなど、結果を左右する不明点をまとめて尋ねる。例を求められた場合は前提を明記する。
2. 条件、行動、対象を優先順に並べる。実行するのは条件に合う使用可能な最初の行動だけ。無条件の行動で後続が隠れないか、資源を繰り返し消費しないか確認する。消耗品、逃走、手動待機は指定がある場合に加える。
3. 単純な基準には `conditions`、複合条件には `when`、対象には `target` と `scores` を使う。`move` と `choice` は[行動名一覧](../../skills/obelisk-battle-config/references/actions.json)と大文字小文字まで照合する。不明な名前はゲーム内の表記かエクスポートを求める。
4. 基準未満、同値、再使用待ち、対象の情報不足、行動不能を検討する。低 HP で攻撃しない場合は回復の直後に同条件の `Wait` を置き、その後に攻撃を置く。HP 不明の扱いは別に確認する。[アリーナの例](../../skills/obelisk-battle-config/assets/arena.obelisk.json)を参照。

## 検査と納品

- UTF-8 の `名前.obelisk.json` を 1 つ渡し、優先順を簡潔に説明する。テキストなら完全な JSON ブロックを 1 つと保存方法を示す。JSON のみの指定を守る。
- Python 3.10 以降があれば Skill 直下で `python scripts/check.py <path>` を実行し、修正後に再検査する。プロジェクトの仮想環境があれば使用する。構造と行動名の検査であり、式の解析や所持品は別に確認する。
- ソースとテスト環境があれば `OBELISK_CONFIG_FILE` に絶対パスを設定し、`gradlew.bat testDebugUnitTest --tests "*.DocumentedProgramsTest.checkSelectedFile" --rerun-tasks` を実行する。環境変数を戻す。実行した検査の結果だけを報告する。
- **設定 → 戦闘 → 戦闘設定 → インポート** を案内する。資源と順序の確認、適用、各ラウンドの開始、認証、自動切り替えの割り当てはユーザーが行う。
