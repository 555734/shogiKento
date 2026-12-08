#!/usr/bin/env python3
"""USI peer for the evaluation-graph sweep test; never used by the app.

EvalDir names a folder holding answers.tsv (position sfen without the ply, TAB, the move to return).
Every searched position is appended to requests.txt there. The score is ten times the ply, reported
from the side to move as a real engine does, so the app must turn it back into a sente-based value.
"""
import os,sys
answers={};folder=None;current=None
for command in sys.stdin:
 command=command.strip()
 if command=='usi':print('usiok',flush=True)
 elif command=='isready':print('readyok',flush=True)
 elif command.startswith('setoption name EvalDir value '):
  folder=command.split(' value ',1)[1]
  with open(os.path.join(folder,'answers.tsv'),encoding='utf-8') as f:
   for line in f:
    key,move=line.rstrip('\n').split('\t');answers[key]=move
 elif command.startswith('position sfen '):current=command[len('position sfen '):]
 elif command.startswith('go '):
  fields=current.split(' ');key=' '.join(fields[:3]);ply=int(fields[3])-1;side=1 if fields[1]=='b' else -1
  with open(os.path.join(folder,'requests.txt'),'a',encoding='utf-8') as f:f.write(current+'\t'+command+'\n')
  move=answers.get(key,'resign')
  print(f'info depth 9 multipv 1 score cp {ply*10*side} nodes 50000 pv {move}',flush=True)
  print(f'bestmove {move}',flush=True)
 elif command=='stop':pass
 elif command=='quit':break
