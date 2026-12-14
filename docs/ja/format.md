# 戦闘設定のファイル形式

UTF-8 の `.obelisk.json` 1 ファイルに設定 1 つ、上限は 1 MiB（1,048,576 バイト）です。必須項目を残し、識別子は大文字と小文字を区別してください。 [入門例](../../skills/obelisk-battle-config/assets/starter.obelisk.json)

## ファイルとタグ

ルートは `format`、`version`、`program` です。`format` は `obelisk-battle-program` 固定です。全ルール有効なら整数 `5` を使い、`enabled` は省略可能ですが `false` は使えません。無効なルールがあれば `6` にして全ルールに真偽値 `enabled` を指定します。`program.name` は前後の空白を除いて空にできません。各タグ配列には重複しない文字列を 1 つ以上入れます。

| 項目 | 指定できる値 |
| --- | --- |
| `worldTags` | `Persistent`, `Isekai` |
| `buildTags` | `OneHanded`, `TwoHanded`, `DualWield`, `Niten`, `Staff`, `Unarmed`, `OneHandedMage`, `TwoHandedMage`, `DualWieldMage`, `NitenMage` |
| `sceneTags` | `General`, `Arena`, `Battle1000`, `Item`, `Tower`, `Colosseum`, `Encounter` |

`General` は単独で使います。タグは用途の説明です。自動切り替えはアプリで設定します。端末の `id`、`layout`、アカウント、ペルソナ、装備セットの割り当ては不要です。共通設定がなければ `variables` は `{}` にします。`blocks` は優先順の配列です。空のまま保存できますが適用できません。

## ルールの項目

| 項目 | 意味 |
| --- | --- |
| `enabled` | `true` で判定し、`false` なら保存したまま飛ばします。 |
| `conditions` | 3 要素の組をすべて満たす必要があります。条件なしは `[]` です。 |
| `move`, `choice` | 行動の種類と名前です。空でも `choice` は必要です。 |
| `aim` | 敵の先頭 `First`、最後 `Last`、判明している HP 割合が最低の `Lowest`。自分向けは `First` です。 |
| `group` | 共通設定のキー。未指定は空文字列です。 |
| `when` | プレイヤー側の式を文字列で指定します。`conditions` と併用し、追加条件がなければ `"true"` です。 |
| `scores` | 対象の評価式の配列。`[]` なら `aim` を使います。先頭から比較し、最初に差がついた値の大きい敵を優先します。同点なら先に現れた敵を選びます。 |
| `reason` | `Wait` で表示するメッセージです。それ以外は空文字列です。 |

任意の `target` で敵を絞り、`scope` で戦闘スタイル、`scene` で個別の戦闘の種類を限定します。不要なら省略します。`General` はここで全種類を意味しません。世界は `when` に `world("Persistent")` と書きます。

`[["Health", "Below", 40], ["Enemies", "AtLeast", 2]]` は HP 40% 未満かつ対象が 2 体以上です。`Below` は未満、`AtLeast` は以上です。`Health`、`Mana`、`Spirit`、`Charge` は 0～100 の整数の割合、`Enemies`、`Round` は 0 以上の整数です。不明な値では成立しません。

## 行動名

| `move` | `choice` |
| --- | --- |
| `Attack`, `Defend`, `Focus`, `Spirit`, `Wait` | `""` 順に攻撃、防御、集中、構えの切り替え、手動操作待ちです。 |
| `Item` | `Health Potion`, `Mana Draught`, `Spirit Gem` |
| `Skill` | `Shield Bash`, `Great Cleave`, `Scan`, `Flee` |
| `Spell` | `Cure`, `Regen`, `Imperil`, `Elemental tier 3` |

[行動名一覧](../../skills/obelisk-battle-config/references/actions.json) で各行動の正確な名前を確認します。対象が必要なのは `Attack`、`Flee` 以外のスキル、敵向けの魔法です。`Elemental tier 1` から `Elemental tier 3` は装備の魔法ダメージが最も高い属性を使います。使用不可や対象なしなら次へ進みます。`Wait` は操作をユーザーに戻し、一致しなければ送信しません。

## 式と対象

式ごとに最大 256 トークン、構文解析の再帰は 40 階層までです。0 は偽で、既知かつ 0 以外の条件だけが成立します。文字列引数の二重引用符は JSON 内でエスケープします。演算子と括弧は次のとおりです。

`and` `or` `not` `==` `!=` `<` `<=` `>` `>=` `+` `-` `*` `/` `%` `( )`

```json
{
  "when": "mp >= 25 and scene(\"Arena\")",
  "target": "known(targetHP) and targetHP > 0",
  "scores": ["boss", "-targetHP"]
}
```

アリーナで MP が 25% 以上のとき、ボスを優先し、次に HP 割合の低い敵を選びます。評価値が 1 つでも不明な敵は除外します。`hp` は自分、`targetHP` は敵です。

- `hp`、`mp`、`sp`、`oc` は割合です。`health`、`mana`、`spirit`、`maxHealth`、`maxMana`、`maxSpirit` は実数値です。`stance` は構えの有効状態です。
- `alive` は選択可能な敵、`enemies` は全敵の数です。`round`、`rounds`、`left` は現在、合計、後続のラウンド数です。`slot`、`targetHP`、`targetMP`、`targetSP`、`boss`、`effect("Imperiled")` は敵の情報を使います。自分の条件では `count(boss) > 0` と書けます。
- `ready("Cure")` は使用可能か、`cooldown("Cure")` は待ち時間を調べます。`buff("Regen")` と `effect("Imperiled")` は残りターン数を返します。効果なしは -1、永続または自動詠唱は 9999、期間を読めない場合は不明です。未付与は `buff("Regen") < 0` で確認します。
- `known(x)` で不明と 0 を区別します。`default(x, y)` は不明時に `y` を使います。`between(x, a, b)` は両端を含み、`if(test, yes, no)` で値を選びます。

## 共通設定

以下は `program.variables` 全体です。`group` が `""` のルールでは `when` に `"需要治疗"` を使えます。

```json
{
  "": {
    "values": [{"scope": "let", "name": "需要治疗", "value": "hp <= 40"}],
    "guards": ["known(hp)"]
  }
}
```

各グループに `values` と `guards` の配列が必要です。変数は参照前に順に定義します。名前は文字か下線で始め、以降は数字も使えます。漢字も使えます。名前の重複や組み込み名、論理キーワードとの衝突は禁止です。ガードが 1 つでも成立しなければ、無条件の攻撃を含めグループ全体を飛ばします。

`let` は判断ごとに評価します。`wave` はラウンド中、`fight` は戦闘終了まで、`slotvar` は敵ごとにラウンド中の状態を保持します。`prior("name")` は状態を持つ変数の前回値を読みます。初回は不明の場合があるため `default(prior("lastHP"), hp)` のように処理します。
