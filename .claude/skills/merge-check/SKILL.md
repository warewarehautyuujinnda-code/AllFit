---
name: merge-check
description: Checks a FitLog pull request as thoroughly as possible before it can be merged — merges the latest main into it, waits for CI and Codex on the latest commit, has a separate AI compare it with the Issue, tries screen changes on the emulator, then marks the commit so that auto-merge.yml can merge it. Use after opening a FitLog PR (kaizen step 5), or when the user asks to check or merge a PR, e.g. "#135 を確認して", "マージまでやって", "/merge-check 135".
---

# merge-check — マージ前の確認

PR の番号を1つ受け取り、内容が間違っていないかを確かめ、合格したコミットに `ai-review` の印を付ける。
マージするのは `auto-merge.yml` か作者本人。**`gh pr merge` やマージ用の API を自分で呼ばない。**

確認はすべて **PR の最新コミット** に対して行う。コミットを足したら、1 からやり直す。
直して確認し直すのは **3回まで**。それでも通らなければ「止めるとき」に進む。

## 1. 最新の main に合わせる

- その PR のブランチの worktree で `origin/main` を取り込み、push する（force push はしない）。
- 変更がぶつかったら、両方の意図を残して直す。どちらを残すべきか分からなければ止める。
- CI の `build` が最新コミットで成功するのを待つ。失敗したら原因を直す。

## 2. Codex のレビュー

- Codex が自動でレビューするのは PR を開いたときだけ。コミットを足したら PR に `@codex review` とコメントする。
- Codex のまとめコメントにある `codex-review-state` の `commit_sha` が最新コミットと同じで、
  `status` が `completed` になるまで待つ。`failed` なら一度だけ呼び直す。
- **30分** 待っても完了しなければ、合格にせず止める。
- 指摘は1件ずつコードで確かめる。正しければ直す。直さないなら理由を返信してから解決済みにする。
  返信なしで解決済みにしない。

## 3. 別の AI の確認

実装の経緯を知らない AI（サブエージェント。使えないツールでは新しいセッション）に見てもらう。
渡すのは Issue の本文、`git diff origin/main...HEAD` の結果、`AGENTS.md` だけ。実装の説明や自分の見立ては渡さない。

次の5つに、それぞれ「合格 / 不合格 / 判断できない」と、根拠の `ファイル:行` を返してもらう。

1. Issue の要望を満たしているか
2. 関係のない変更が混ざっていないか
3. `AGENTS.md` の決まりを破っていないか
4. 記録の保存・削除・送信の動きが変わらないか
5. 直した不具合や計算を確かめるテストがあるか

- 「判断できない」は合格にしない。自分で確かめて根拠を示せなければ止める。
- 4 で動きが変わる、または判断できないなら、PR に `needs-human` ラベルを付ける。
  付いたことを `gh pr view` で確かめ、付けられなければ `ai-review` の印を付けずに止める。
  意図した変更で、ほかがすべて合格なら確認は続けてよい（マージは作者本人が行う）。

## 4. 画面の確認

`app/src/main/java/com/hinata/fitlog/ui/` か `app/src/main/res/` を変えた PR だけ行う。

- エミュレータに入れ、変えた箇所を実際に操作する。
- 文字は `uiautomator dump` で確かめ、スクリーンショットは見た目の確認だけに使う。
- 動かせなければ、合格にせず止める。

## 5. 結果を残して印を付ける

1. 結果を PR にコメントする。1〜4 それぞれの結果と根拠、確認したコミットを書く。やっていないことは「未確認」と書く。
2. PR の先頭のコミットを取り直す。確認したコミットと違えば、印を付けずに 1 からやり直す。
3. すべて合格のときだけ印を付ける。

```bash
gh api "repos/{owner}/{repo}/statuses/$SHA" -f state=success -f context=ai-review \
  -f description="確認に合格" -f target_url="$COMMENT_URL"
```

4. 「自動マージの判定」のコメントが、確認したコミットについて出るのを待つ。
   **40分** 待っても出なければ、`gh run list --workflow auto-merge.yml` で実行の結果を調べ、作者に伝える。
   - **マージした**: `main` のビルドの成功まで見届けて報告する。
   - **自動マージできる**（試運転中）、**本人確認待ち**: 作者に PR のリンクと理由を伝えて終わる。
   - **判定できなかった**: `gh workflow run auto-merge.yml` で一度だけやり直す。だめなら止める。
   - **マージしない（main が進んだ）**: 1 からやり直す。これは3回には数えない。
   - **マージしない（それ以外）**: 理由を直して 1 からやり直す。

## 止めるとき

- 印は付けない。何が通らなかったか、何を試したか、作者に決めてほしいことを PR にコメントし、作者に伝える。
- 作者が `hold` ラベルを付けた PR は、外されるまで触らない。AI は `hold` と `needs-human` を外さない。
