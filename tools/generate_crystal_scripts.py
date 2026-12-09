# Generates the crystal encounter scripts (crystal_main, crystal_rider_1-3, crystal_<dimension>_1-3).
# Set the coordinates below (every TODO), then run: python tools/generate_crystal_scripts.py
import os
OUT=os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'run', 'config', 'mobforge', 'scripts')
KINDS={1:'hell',2:'heaven',3:'sculk'}
BLOCK={1:'minecraft:netherrack',2:'minecraft:quartz_block',3:'minecraft:sculk'}
def P(x,y,z): return '{"x":%d,"y":%d,"z":%d}'%(x,y,z)
GROUP=P(0,64,0); GUARDS=P(0,64,6); CRYSTAL=P(-4,64,20)
# Guard sides: 8 pedestals per side (blocks appear on pedestal 1..8 in gate order)
def pedestal(side,i): return P(-30+side*20, 65, -10+i)      # TODO coords
ENTRY={1:(-12,64,-8),2:(0,64,-12),3:(12,64,-8)}               # TODO coords: course portals 1-3
def module_base(k,n): return (200*k, 64, 200*n)                # TODO coords: each module's own spot
hdr='# Generated layout: every coordinate marked TODO is a placeholder. Move the markers with the workshop helpers (F8/F9).\n'

def ind(lines, d): return ['    '*d+l for l in lines]

# ---------- module scripts ----------
for k,kn in KINDS.items():
  for n in (1,2,3):
    m=f'{kn}_{n}'; bx,by,bz=module_base(k,n)
    L=[f'script crystal_{m}','',
       f'# Ice course module {kn} {n} of the crystal encounter. Started by a crystal_rider_* script, never on its own.',
       f'# Reads: list in_{m} (the rider), ans_{m} (correct exit: 1 hell, 2 heaven, 3 sculk), side_{m} (whose guard side',
       f'# shows the gate blocks: 1 hell, 2 heaven, 3 sculk). Reports res_{m}: 1 correct exit, 2 wrong exit or down.',
       hdr.strip(),'',
       f'variable(name="res_{m}", value="0")',
       f'sequence(name="gate_{m}", length=8, options=3, answer="ans_{m}", hits=3)']
    for i in range(1,9): L.append(f'variable(name="hit_{m}_{i}", value="0")')
    L.append('# Clear this rider\'s guard side.')
    for s in (1,2,3):
      L.append(f'if var("side_{m}") == {s}:')
      for i in range(1,9): L.append(f'    set_block(block="minecraft:air", location={pedestal(s,i)})')
    L+=[f'boat(player="in_{m}", action="remove")',
        f'teleport(player="in_{m}", location={P(bx,by,bz)}, yaw=0)    # TODO jump course start',
        f'eventbox(name="jump_end", min={P(bx-2,by,bz+20)}, max={P(bx+2,by+3,bz+22)})    # TODO end of the jump course']
    for i in range(1,9):
      L.append(f'eventbox(name="gate_{i}", min={P(bx-3,by,bz+30+10*i)}, max={P(bx+3,by+3,bz+31+10*i)})    # TODO gate {i}')
    for e in (1,2,3):
      L.append(f'eventbox(name="exit_{e}", min={P(bx-12+8*e,by,bz+130)}, max={P(bx-9+8*e,by+3,bz+132)})    # TODO {KINDS[e]} exit')
    L+=['',f'wait(condition="box_triggers(\\"jump_end\\") >= 1 or standing(\\"in_{m}\\") < 1", timeout="15m")',
        f'if standing("in_{m}") < 1:',f'    variable(name="res_{m}", value="2")','else:',
        f'    boat(player="in_{m}", location={P(bx,by,bz+24)}, yaw=0, locked=true)    # TODO boat start on the ice',
        f'    while var("res_{m}") == 0, max_iterations=72000:']
    body=[]
    for i in range(1,9):
      body.append(f'if box_triggers("gate_{i}") >= 1 and var("hit_{m}_{i}") == 0:')
      body.append(f'    variable(name="hit_{m}_{i}", value="1")')
      for s in (1,2,3):
        body.append(f'    if var("side_{m}") == {s}:')
        body.append(f'        if var("gate_{m}_{i}") == 1:')
        body.append(f'            set_block(block="{BLOCK[1]}", location={pedestal(s,i)})')
        body.append(f'        else:')
        body.append(f'            if var("gate_{m}_{i}") == 2:')
        body.append(f'                set_block(block="{BLOCK[2]}", location={pedestal(s,i)})')
        body.append(f'            else:')
        body.append(f'                set_block(block="{BLOCK[3]}", location={pedestal(s,i)})')
        body.append(f'        sound(sound_id="minecraft:block.note_block.chime", location={pedestal(s,i)})')
    for e in (1,2,3):
      body.append(f'if var("res_{m}") == 0 and box_triggers("exit_{e}") >= 1:')
      body.append(f'    if var("ans_{m}") == {e}:')
      body.append(f'        variable(name="res_{m}", value="1")')
      body.append(f'    else:')
      body.append(f'        kill(player="in_{m}")')
      body.append(f'        variable(name="res_{m}", value="2")')
    body.append(f'if var("res_{m}") == 0 and standing("in_{m}") < 1:')
    body.append(f'    variable(name="res_{m}", value="2")')
    L+=ind(body,2)
    L.append(f'boat(player="in_{m}", action="remove")')
    open(f'{OUT}/crystal_{m}.mfs','w').write('\n'.join(L)+'\n')

# ---------- rider scripts ----------
for r in (1,2,3):
  L=[f'script crystal_rider_{r}','',
     f'# Rides the three courses the round\'s plan gives the rider of course portal {r} (list rider_{r}).',
     f'# Started by crystal_main. Reports done_{r}: 1 all three courses cleared (a chain breaks), 2 failed.','',
     f'variable(name="done_{r}", value="0")',
     f'revive_point(player="rider_{r}", location={GUARDS})    # going down on a course puts you with the guards']
  for s in (1,2,3):
    L.append(f'if var("done_{r}") == 0:')
    for k,kn in KINDS.items():
      for n in (1,2,3):
        m=f'{kn}_{n}'
        L+=[f'    if var("k_{r}_{s}") == {k} and var("m_{r}_{s}") == {n}:',
            f'        players(list="in_{m}", action="set", from="rider_{r}")',
            f'        variable(name="ans_{m}", operation="copy", value="ans_{r}_{s}")',
            f'        variable(name="side_{m}", operation="copy", value="start_{r}")',
            f'        run_script(script="crystal_{m}", wait=true)',
            f'        if var("res_{m}") != 1:',
            f'            variable(name="done_{r}", value="2")']
  L+=[f'if var("done_{r}") == 0:',
      f'    variable(name="done_{r}", value="1")',
      f'    teleport(player="rider_{r}", location={GROUP})',
      f'    variable(name="chains", operation="increment", value="1")',
      f'    message(text="A chain on the crystal shatters!", style="title", color="aqua")',
      f'revive_point(player="rider_{r}", action="clear")']
  open(f'{OUT}/crystal_rider_{r}.mfs','w').write('\n'.join(L)+'\n')

# ---------- main ----------
L=['script crystal_main','',
 '# Encounter 2: the chained crystal. Start it from the raid\'s pocket script between encounter_start() and',
 '# encounter_end(), for example:',
 '#     encounter_start(name="crystal")',
 '#     run_script(script="crystal_main", wait=true)',
 '#     if var("crystal_cleared") == 1:',
 '#         encounter_end(spawn={...})',
 '#     else:',
 '#         wipe()',
 '# Do not attach crystal_main, crystal_rider_* or crystal_<dimension>_<n> to the pocket themselves.',
 '# Dimensions are numbered 1 hell, 2 heaven, 3 sculk. Each round: waves, then 4 random players get Luck and may use',
 '# the course portals; 3 of them ride. The whole round is planned before the portals open, so the 9 modules are',
 '# each ridden exactly once and the three first courses are in three different dimensions.',
 hdr.strip(),'',
 f'building(build_id="echelon-core:crystal", action="add", location={CRYSTAL})    # TODO crystal building']
for c in range(1,9):
  L.append(f'building(build_id="echelon-core:crystal_chain_{c}", action="add", location={CRYSTAL})    # TODO chain {c}')
  L.append(f'variable(name="chain_gone_{c}", value="0")')
L+=['variable(name="crystal_cleared", value="0")','variable(name="chains", value="0")','variable(name="round", value="0")']
for i,(x,y,z) in ENTRY.items():
  L.append(f'eventbox(name="entry_{i}", min={P(x-1,y,z)}, max={P(x+1,y+2,z)}, player_variable="entry_{i}_in")    # TODO course portal {i}')
L+=['','while var("chains") < 8 and var("round") < 4, max_iterations=4:']
B=['variable(name="round", operation="increment", value="1")',
   '# Waves',
   f'mob_spawn(mob_id="minecraft:stray", location={P(0,64,12)}, offset={P(6,0,6)}, count=6, tag="crystal_wave")    # TODO waves',
   'wait(condition="dead(\\"crystal_wave\\")", timeout="60m")',
   '# Plan the round: first dimension per course portal, then the other 6 courses (2 of each), then the modules.',
   'shuffle(name="start", count=3)','shuffle(name="deck", count=6)']
for k in (1,2,3): B+= [f'shuffle(name="mod_{k}", count=3)', f'variable(name="n_{k}", value="0")']
deal={(1,2):1,(1,3):2,(2,2):3,(2,3):4,(3,2):5,(3,3):6}
for r in (1,2,3):
  B.append(f'variable(name="k_{r}_1", operation="copy", value="start_{r}")')
  for s in (2,3):
    d=deal[(r,s)]
    B+=[f'if var("deck_{d}") <= 2:',f'    variable(name="k_{r}_{s}", value="1")','else:',
        f'    if var("deck_{d}") <= 4:',f'        variable(name="k_{r}_{s}", value="2")','    else:',
        f'        variable(name="k_{r}_{s}", value="3")']
for r in (1,2,3):
  for s in (1,2,3):
    for k in (1,2,3):
      B.append(f'if var("k_{r}_{s}") == {k}:')
      B.append(f'    variable(name="n_{k}", operation="increment", value="1")')
      for c in (1,2,3):
        B.append(f'    if var("n_{k}") == {c}:')
        B.append(f'        variable(name="m_{r}_{s}", operation="copy", value="mod_{k}_{c}")')
    if s<3: B.append(f'variable(name="ans_{r}_{s}", operation="copy", value="k_{r}_{s+1}")')
    else: B.append(f'variable(name="ans_{r}_{s}", operation="random", min=1, max=3)')
B+=['# Who may ride: 4 random players get Luck; the group decides which 3 of them go.',
    'effect(effect_id="minecraft:luck", action="remove")',
    'players(list="pool", action="set")','players(list="chosen", action="clear")',
    'players(list="chosen", action="take", from="pool", count=4)',
    'effect(effect_id="minecraft:luck", player_id="chosen", action="apply")',
    'message(text="The crystal calls you. Three of you may enter its portals.", player="chosen", style="title", color="aqua")',
    'players(list="riders", action="clear")']
for i in (1,2,3):
  B+=[f'players(list="rider_{i}", action="clear")', f'players(list="entry_{i}_in", action="clear")',
      f'building(build_id="echelon-core:crystal_portal_{i}", action="add", location={P(*ENTRY[i])})    # TODO portal look']
B+=['while count("rider_1") < 1 or count("rider_2") < 1 or count("rider_3") < 1, max_iterations=72000:']
W=[]
for i in (1,2,3):
  W+=[f'if count("entry_{i}_in") >= 1:',
      f'    if count("rider_{i}") < 1:',
      f'        players(list="cand", action="set", from="entry_{i}_in")',
      '        players(list="cand", action="keep", from="chosen")',
      '        players(list="cand", action="remove", from="riders")',
      f'        players(list="rider_{i}", action="take", from="cand", count=1)',
      f'        players(list="riders", action="add", from="rider_{i}")',
      f'        if count("rider_{i}") >= 1:',
      f'            building(build_id="echelon-core:crystal_portal_{i}", action="delete", location={P(*ENTRY[i])})',
      f'            run_script(script="crystal_rider_{i}")',
      f'    players(list="bounced", action="set", from="entry_{i}_in")',
      f'    players(list="bounced", action="remove", from="rider_{i}")',
      f'    teleport(player="bounced", location={GROUP})',
      '    message(text="The portal rejects you.", player="bounced", style="actionbar", color="red")',
      f'    players(list="entry_{i}_in", action="clear")']
W.append('wait(duration="5t")')
B+=ind(W,1)
B+=['effect(effect_id="minecraft:luck", player_id="chosen", action="remove")',
    '# The round runs until every rider has cleared or failed their courses; chains break as riders finish.',
    'while running("crystal_rider_1") or running("crystal_rider_2") or running("crystal_rider_3"), max_iterations=72000:']
C=[]
for c in range(1,9):
  C+=[f'if var("chains") >= {c} and var("chain_gone_{c}") == 0:',
      f'    variable(name="chain_gone_{c}", value="1")',
      f'    building(build_id="echelon-core:crystal_chain_{c}", action="delete", location={CRYSTAL})',
      f'    sound(sound_id="minecraft:block.chain.break", location={CRYSTAL})']
C.append('wait(duration="5t")')
B+=ind(C,1)
B+=C[:-1]   # chains broken by the last rider
L+=ind(B,1)
L+=['','if var("chains") < 8:',
    '    message(text="The crystal holds. Its chains drag you down.", style="title", color="dark_red")',
    '    wipe()',
    '    wait(duration="10s")',
    'else:',
    '    message(text="The last chain breaks!", style="title", color="aqua")',
    '    variable(name="crystal_cleared", value="1")',
    f'    teleport(location={GROUP})',
    '    # Next: the second set of portals with two players per boat (to be written).']
open(f'{OUT}/crystal_main.mfs','w').write('\n'.join(L)+'\n')
print('ok')
