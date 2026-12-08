# Shogi Kento

Native Android and iOS shogi with offline TsuyouraOu11micro analysis.

1.20.0（29）では、「過去の棋譜」に成績分析を加えました。コピーして取り込んだ棋譜を、棋譜に載っている自分のアカウント名（複数サイト可）で集計し、勝率のドーナツグラフ、自動でまとめる「ひとことで」、直近20局の勝ち負け、勝ち越し数・勝率の推移、月別、先手後手別、何手で負けたか／勝ったか、終局の内訳、相手の強さ別（段級・レート）、時間帯・曜日別、指し手から判定した戦型（対局の形・自分の戦法・相手の戦法・相居飛車の内訳。行のタップで絞り込み）、棋譜に記載の戦型、棋戦別の成績をグラフで表示します。文字は読みやすい大きさにしています。Android・iOS共通です。[成績分析の説明](native-three-minute/RECORD_ANALYSIS.md)。

同じ1.20.0（29）で、検討を始めるとAIが表示中の手順の全局面を最初から最後まで順に評価し、評価値グラフを埋めるようにしました（1局面50,000ノード・最大750ms、進み具合をグラフ見出しに表示）。Androidは2つ目のAIで並行して、iOSは1つのAIを順番に使います。[評価値グラフの全局面解析](native-three-minute/EVALUATION_GRAPH.md)。

1.19.0（28）では、対局の手触り（着手アニメーション・効果音・振動・成り選択・開始/終局演出）、書体と配色の刷新、オンライン対戦の新しい対局条件・マッチング画面、相手が8秒見つからない時のレートの近いボット（10段階・ボットと明示）を加えました。

1.18.0（27）では、AndroidとiPhoneで対戦できる無料のオンライン対戦（サーバーなし・P2P）に、アカウント・レーティング・ランキングと新しい対局画面を加えました。

オンライン対戦は3分切れ負けと10分切れ負けから選べます（ランダム対戦は同じ持ち時間どうしで対局、ルームは作る側の持ち時間）。ロビーはランダム対戦を中心にし、ルーム対局は小さな「ルームで友だちと対局 ›」から別ページで開きます。AndroidとiOSで共通の方式です。

1.17.0（26）では、検討の手順を分岐ごとに保存します。「手順・分岐」から元の手順や別の枝へ戻り、その先も再生できます。現在のツリーはアプリ再起動後も復元します。[操作と検証](docs/study-variations.md)。

- Android: [native-three-minute](native-three-minute/README.md)（完全無料・登録不要のオンライン対戦：公開NostrリレーでマッチングしP2P UDPで直結、つながらない時はリレー経由。端末の鍵によるアカウント、ランダム対戦のレーティング（Elo）、ランキング、引き継ぎコード。[仕組み](native-three-minute/README.md#オンライン対戦p2pサーバー不要)・[アカウントとレート](native-three-minute/README.md#アカウントとレーティング)）
- iOS: [SwiftUI app, embedded engine and Actions](ios/README.md)（Android版と同じ方式のオンライン対戦。iPhoneとAndroidで対戦できます。[iOS版の説明](ios/README.md#オンライン対戦p2pサーバー不要android版と対戦可)）

This repository contains the verified v1.8.4 artwork and source. Engine: GPL v3; evaluation parameters: MIT. The pinned engine source and full corresponding source archive are prepared by `native-three-minute/scripts/prepare_yaneura.py`. Prebuilt engine cache provenance and SHA-256 are in `native-three-minute/native-cache/manifest.json`.
