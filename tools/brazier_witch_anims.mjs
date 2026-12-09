// Generates the Brazier Witch's GeckoLib animations.
// Run: node tools/brazier_witch_anims.mjs
// Values are in Bedrock animation space: rotation X negative lifts a hanging limb forward (and leans an upright
// part back), Y positive turns to the model's right, Z positive tips towards the model's left.
import { writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';

const out = join(dirname(fileURLToPath(import.meta.url)), '..', 'src', 'main', 'resources', 'assets', 'echelon-core',
    'geckolib', 'animations', 'entity', 'brazier_witch.animation.json');

const SIDES = [['right', 1], ['left', -1]];
const LETTERS = ['a', 'b', 'c', 'd', 'e'];
const r = v => Math.round(v * 100) / 100;
const smooth = v => ({ post: v.map(r), lerp_mode: 'catmullrom' });

/** keys: {time: [x,y,z]}; smooth keys use catmullrom, others are linear. */
function track(keys, isSmooth = true) {
    const result = {};
    for (const [time, value] of Object.entries(keys).sort((a, b) => a[0] - b[0]))
        result[Number(time).toFixed(2).replace(/0$/, '').replace(/\.$/, '.0')] = isSmooth ? smooth(value) : value.map(r);
    return result;
}

function bones(spec, isSmooth = true) {
    const result = {};
    for (const [bone, channels] of Object.entries(spec)) {
        result[bone] = {};
        for (const [channel, keys] of Object.entries(channels)) result[bone][channel] = track(keys, isSmooth);
    }
    return result;
}

function merge(...parts) {
    const result = {};
    for (const part of parts) for (const [bone, channels] of Object.entries(part))
        result[bone] = { ...(result[bone] || {}), ...channels };
    return result;
}

/** Both main arms and the brazier's carrier lift together by `x` degrees (negative lifts). */
function carry(keys, bowl = {}) {
    const arm = {}, carrier = {};
    for (const [time, x] of Object.entries(keys)) { arm[time] = [x, 0, 0]; carrier[time] = [x, 0, 0]; }
    const spec = { arm_upper_right: { rotation: arm }, arm_upper_left: { rotation: arm }, brazier_arm: { rotation: carrier } };
    if (Object.keys(bowl).length) spec.brazier = { rotation: bowl };
    return spec;
}

/** One pose per time for all ten mane arms: pose(side sign, letter index) -> [seg1, seg2, seg3] rotations. */
function mane(poses) {
    const spec = {};
    for (const [side, s] of SIDES) LETTERS.forEach((letter, index) => {
        for (let seg = 1; seg <= 3; seg++) {
            const keys = {};
            for (const [time, pose] of Object.entries(poses)) keys[time] = pose(s, index)[seg - 1];
            spec[`mane_arm_${side}_${letter}${seg}`] = { rotation: keys };
        }
    });
    return spec;
}

/** The arms writhe: a slow wave along each arm, every arm on its own phase. */
function writhe(length, amount, lift = 0, forward = 0) {
    const poses = {};
    for (let step = 0; step <= 4; step++) {
        const time = length * step / 4;
        poses[time] = (s, index) => {
            const phase = step / 4 * Math.PI * 2 + index * 1.3 + (s > 0 ? 0 : 0.7);
            return [
                [0, -s * forward + 2 * Math.cos(phase), s * (lift + amount * Math.sin(phase))],
                [0, 0, s * (lift * 0.5 + amount * 1.3 * Math.sin(phase - 0.9))],
                [0, 0, s * (amount * 1.6 * Math.sin(phase - 1.8))],
            ];
        };
    }
    return mane(poses);
}

const animations = {};
function animation(name, length, loop, ...parts) {
    animations[name] = { ...(loop ? { loop } : {}), animation_length: length, bones: merge(...parts) };
}

// ---------------------------------------------------------------- idle and glide

animation('misc.idle', 4, true,
    bones({
        root: { position: { 0: [0, 0, 0], 1: [0, 0.35, 0], 2: [0, 0.6, 0], 3: [0, 0.3, 0], 4: [0, 0, 0] } },
        chest: { rotation: { 0: [0, 0, 0], 2: [1.5, 0, 0.8], 4: [0, 0, 0] } },
        head: { rotation: { 0: [0, 0, 0], 1.3: [2, 3, 1.5], 2.7: [-1, -3, -1], 4: [0, 0, 0] } },
        jaw: { rotation: { 0: [0, 0, 0], 2: [6, 0, 0], 4: [0, 0, 0] } },
        hat_mid: { rotation: { 0: [0, 0, 0], 2: [1, 0, 3], 4: [0, 0, 0] } },
        hat_tip: { rotation: { 0: [0, 0, 0], 1.5: [2, 0, 4], 3: [-1, 0, -2], 4: [0, 0, 0] } },
        hat_tip2: { rotation: { 0: [0, 0, 0], 1.8: [3, 0, 6], 3.2: [-2, 0, -3], 4: [0, 0, 0] } },
        brazier: { rotation: { 0: [3, 0, 0], 1: [0, 0, 1.5], 2: [-3, 0, 0], 3: [0, 0, -1.5], 4: [3, 0, 0] } },
        cloak2: { rotation: { 0: [0, 0, 0], 2: [0.8, 0, 0.5], 4: [0, 0, 0] } },
        cloak3: { rotation: { 0: [0, 0, 0], 2: [1, 0, -0.6], 4: [0, 0, 0] } },
        lurker_right: { rotation: { 0: [0, 0, 0], 1: [0, -12, 0], 2.4: [0, 6, 0], 4: [0, 0, 0] } },
        lurker_left: { rotation: { 0: [0, 0, 0], 1.6: [0, 10, 0], 3: [0, -8, 0], 4: [0, 0, 0] } },
        lurker_right_low: { position: { 0: [0, 0, 0], 2: [0, -0.8, 0.6], 4: [0, 0, 0] } },
    }),
    writhe(4, 5));

animation('move.walk', 2, true,
    bones({
        root: { position: { 0: [0, 0.2, 0], 0.5: [0, 0.7, 0], 1: [0, 0.2, 0], 1.5: [0, 0.7, 0], 2: [0, 0.2, 0] } },
        hips: { rotation: { 0: [3, 0, 0], 2: [3, 0, 0] } },
        chest: { rotation: { 0: [4, 0, 1], 1: [4, 0, -1], 2: [4, 0, 1] } },
        head: { rotation: { 0: [-5, 0, 0], 2: [-5, 0, 0] } },
        hat_mid: { rotation: { 0: [-4, 0, 2], 1: [-4, 0, -2], 2: [-4, 0, 2] } },
        hat_tip: { rotation: { 0: [-6, 0, 3], 1: [-6, 0, -3], 2: [-6, 0, 3] } },
        hat_tip2: { rotation: { 0: [-8, 0, 4], 1: [-8, 0, -4], 2: [-8, 0, 4] } },
        // The hem and the brazier trail behind the motion.
        cloak1: { rotation: { 0: [2, 0, 0], 2: [2, 0, 0] } },
        cloak2: { rotation: { 0: [3, 0, 1], 1: [3, 0, -1], 2: [3, 0, 1] } },
        cloak3: { rotation: { 0: [4, 0, -1.5], 1: [4, 0, 1.5], 2: [4, 0, -1.5] } },
        brazier: { rotation: { 0: [10, 0, 3], 0.5: [5, 0, 0], 1: [10, 0, -3], 1.5: [5, 0, 0], 2: [10, 0, 3] } },
    }),
    writhe(2, 4, -6, -14));

// ---------------------------------------------------------------- the flame and the lurkers under the cloak

animation('misc.flame', 1.2, true, bones({
    flame: {
        scale: { 0: [1, 1, 1], 0.3: [1.08, 1.2, 1.08], 0.6: [0.95, 0.9, 0.95], 0.9: [1.05, 1.12, 1.05], 1.2: [1, 1, 1] },
        rotation: { 0: [0, 0, -3], 0.6: [0, 0, 3], 1.2: [0, 0, -3] },
    },
}));
animation('misc.flame_stoked', 0.8, true, bones({
    flame: {
        scale: { 0: [1.5, 1.9, 1.5], 0.2: [1.65, 2.4, 1.65], 0.4: [1.45, 1.8, 1.45], 0.6: [1.6, 2.25, 1.6], 0.8: [1.5, 1.9, 1.5] },
        rotation: { 0: [0, 0, -5], 0.4: [0, 0, 5], 0.8: [0, 0, -5] },
    },
}));
animation('misc.flame_out', 1, true, bones({
    flame: { scale: { 0: [0.02, 0.02, 0.02], 1: [0.02, 0.02, 0.02] }, position: { 0: [0, -2, 0], 1: [0, -2, 0] } },
}));
animation('misc.lurkers_in', 1, true, bones({
    lurker_right: { scale: { 0: [1, 1, 1], 1: [1, 1, 1] } },
}));
const gone = { scale: { 0: [0.02, 0.02, 0.02], 1: [0.02, 0.02, 0.02] }, position: { 0: [0, -3, 5], 1: [0, -3, 5] } };
animation('misc.lurkers_out', 1, true, bones({ lurker_right: gone, lurker_right_low: gone, lurker_left: gone }));

// ---------------------------------------------------------------- attacks

// Brazier Swing, 25 ticks, hits at tick 12: winds up to her right, sweeps the bowl across to her left.
animation('attack.swing', 1.25, false,
    bones(carry({ 0: 0, 0.35: -18, 0.6: -42, 0.8: -30, 1.25: 0 },
        { 0: [0, 0, 0], 0.35: [-10, 0, -28], 0.5: [10, 0, 0], 0.6: [22, 0, 38], 0.85: [8, 0, -14], 1.05: [0, 0, 6], 1.25: [0, 0, 0] })),
    bones({
        chest: { rotation: { 0: [0, 0, 0], 0.35: [-4, 48, -6], 0.6: [10, -58, 6], 0.8: [6, -40, 3], 1.25: [0, 0, 0] } },
        hips: { rotation: { 0: [0, 0, 0], 0.35: [0, 14, 0], 0.6: [4, -18, 0], 1.25: [0, 0, 0] } },
        head: { rotation: { 0: [0, 0, 0], 0.35: [0, -30, 0], 0.6: [0, 30, 0], 1.25: [0, 0, 0] } },
        jaw: { rotation: { 0: [0, 0, 0], 0.5: [22, 0, 0], 0.9: [10, 0, 0], 1.25: [0, 0, 0] } },
        hat_mid: { rotation: { 0: [0, 0, 0], 0.35: [0, 0, 8], 0.6: [0, 0, -14], 0.9: [0, 0, 6], 1.25: [0, 0, 0] } },
        hat_tip: { rotation: { 0: [0, 0, 0], 0.4: [0, 0, 12], 0.68: [0, 0, -20], 0.95: [0, 0, 8], 1.25: [0, 0, 0] } },
        cloak2: { rotation: { 0: [0, 0, 0], 0.35: [0, 6, 0], 0.65: [0, -9, 0], 1.25: [0, 0, 0] } },
        cloak3: { rotation: { 0: [0, 0, 0], 0.4: [0, 9, 0], 0.72: [0, -13, 0], 1.25: [0, 0, 0] } },
    }),
    mane({
        0: () => [[0, 0, 0], [0, 0, 0], [0, 0, 0]],
        0.35: s => [[0, 20, s * 8], [0, 12, 0], [0, 10, 0]],
        0.62: s => [[0, -30, s * 4], [0, -18, 0], [0, -16, 0]],
        1.25: () => [[0, 0, 0], [0, 0, 0], [0, 0, 0]],
    }));

// Ember Scatter, 30 ticks, coals leave at tick 15: draws the bowl back, then flings it forward and up, tipping it.
animation('attack.scatter', 1.5, false,
    bones(carry({ 0: 0, 0.45: 12, 0.75: -72, 1.0: -64, 1.5: 0 },
        { 0: [0, 0, 0], 0.45: [14, 0, 0], 0.72: [-20, 0, 0], 0.8: [-58, 0, 0], 1.0: [-30, 0, 0], 1.25: [8, 0, 0], 1.5: [0, 0, 0] })),
    bones({
        chest: { rotation: { 0: [0, 0, 0], 0.45: [-10, 0, 0], 0.75: [14, 0, 0], 1.0: [10, 0, 0], 1.5: [0, 0, 0] } },
        hips: { rotation: { 0: [0, 0, 0], 0.45: [-4, 0, 0], 0.75: [5, 0, 0], 1.5: [0, 0, 0] } },
        head: { rotation: { 0: [0, 0, 0], 0.45: [-12, 0, 0], 0.75: [10, 0, 0], 1.5: [0, 0, 0] } },
        jaw: { rotation: { 0: [0, 0, 0], 0.7: [28, 0, 0], 1.1: [12, 0, 0], 1.5: [0, 0, 0] } },
        hat_mid: { rotation: { 0: [0, 0, 0], 0.45: [-8, 0, 0], 0.8: [12, 0, 0], 1.1: [-4, 0, 0], 1.5: [0, 0, 0] } },
        hat_tip: { rotation: { 0: [0, 0, 0], 0.5: [-12, 0, 0], 0.88: [18, 0, 0], 1.15: [-6, 0, 0], 1.5: [0, 0, 0] } },
    }),
    mane({
        0: () => [[0, 0, 0], [0, 0, 0], [0, 0, 0]],
        0.45: s => [[0, s * 22, s * 14], [0, 0, s * 10], [0, 0, s * 8]],
        0.78: s => [[0, -s * 34, -s * 6], [0, -s * 14, -s * 8], [0, -s * 10, -s * 10]],
        1.5: () => [[0, 0, 0], [0, 0, 0], [0, 0, 0]],
    }));

// Grasping Mane, 44 ticks: the arms rear up for 16 ticks, lash out, hold what they caught, and let go at tick 40.
const reared = s => [[0, s * 10, s * 34], [0, 0, s * 28], [0, 0, s * 24]];
const lashed = (s, index) => [[0, -s * (30 + index * 4), -s * 16], [0, -s * 14, -s * 20], [0, -s * 10, -s * 26]];
const clutch = (s, index) => [[0, -s * (38 + index * 3), -s * 10], [0, -s * 22, -s * 30], [0, -s * 18, -s * 36]];
animation('attack.grasp', 2.2, false,
    bones({
        chest: { rotation: { 0: [0, 0, 0], 0.8: [-8, 0, 0], 1.0: [14, 0, 0], 2.0: [10, 0, 0], 2.2: [0, 0, 0] } },
        head: { rotation: { 0: [0, 0, 0], 0.8: [-14, 0, 0], 1.0: [12, 0, 0], 1.4: [12, 8, 0], 1.8: [12, -8, 0], 2.2: [0, 0, 0] } },
        jaw: { rotation: { 0: [0, 0, 0], 0.8: [8, 0, 0], 1.0: [34, 0, 0], 2.0: [26, 0, 0], 2.2: [0, 0, 0] } },
        hat_mid: { rotation: { 0: [0, 0, 0], 0.8: [-8, 0, 0], 1.05: [12, 0, 0], 2.2: [0, 0, 0] } },
        hat_tip: { rotation: { 0: [0, 0, 0], 0.85: [-12, 0, 0], 1.12: [18, 0, 0], 2.2: [0, 0, 0] } },
        brazier: { rotation: { 0: [0, 0, 0], 0.8: [-8, 0, 0], 1.05: [12, 0, 0], 1.5: [-5, 0, 0], 2.2: [0, 0, 0] } },
    }),
    mane({
        0: () => [[0, 0, 0], [0, 0, 0], [0, 0, 0]],
        0.5: reared, 0.8: reared, 1.0: lashed, 1.3: clutch, 1.6: lashed, 2.0: clutch,
        2.2: () => [[0, 0, 0], [0, 0, 0], [0, 0, 0]],
    }));

// Cinder Slam, 88 ticks: lifts the bowl overhead (20), slams it down (impact at 26), stays spent with the bowl
// stuck in the ground until tick 76, then rises. The whole body drops with the slam so the bowl reaches the ground.
animation('attack.slam', 4.4, false,
    bones(carry({ 0: 0, 1.0: -150, 1.15: -155, 1.3: -10, 3.8: -10, 4.4: 0 },
        { 0: [0, 0, 0], 0.5: [70, 0, 0], 1.0: [150, 0, 0], 1.15: [155, 0, 0], 1.3: [10, 0, 0], 3.8: [10, 0, 0], 4.4: [0, 0, 0] })),
    bones({
        root: { position: { 0: [0, 0, 0], 1.0: [0, 3, 0], 1.15: [0, 3.5, 0], 1.3: [0, -8.5, 0], 2.55: [0, -7.7, 0], 3.8: [0, -8.5, 0], 4.4: [0, 0, 0] } },
        chest: { rotation: { 0: [0, 0, 0], 1.0: [-14, 0, 0], 1.3: [2, 0, 0], 2.55: [0, 0, 0], 3.8: [2, 0, 0], 4.4: [0, 0, 0] } },
        hips: { rotation: { 0: [0, 0, 0], 1.0: [-5, 0, 0], 1.3: [0, 0, 0], 3.8: [0, 0, 0], 4.4: [0, 0, 0] } },
        head: { rotation: { 0: [0, 0, 0], 1.0: [-20, 0, 0], 1.3: [26, 0, 0], 2.55: [32, 0, 4], 3.8: [26, 0, 0], 4.4: [0, 0, 0] } },
        jaw: { rotation: { 0: [0, 0, 0], 1.0: [30, 0, 0], 1.3: [10, 0, 0], 1.9: [20, 0, 0], 2.55: [8, 0, 0], 3.2: [20, 0, 0], 3.8: [8, 0, 0], 4.4: [0, 0, 0] } },
        hat_mid: { rotation: { 0: [0, 0, 0], 1.0: [-12, 0, 0], 1.35: [20, 0, 0], 1.7: [8, 0, 0], 3.8: [10, 0, 0], 4.4: [0, 0, 0] } },
        hat_tip: { rotation: { 0: [0, 0, 0], 1.0: [-16, 0, 0], 1.42: [30, 0, 0], 1.8: [10, 0, 0], 3.8: [14, 0, 0], 4.4: [0, 0, 0] } },
        hat_tip2: { rotation: { 0: [0, 0, 0], 1.0: [-18, 0, 0], 1.5: [36, 0, 0], 1.9: [12, 0, 0], 3.8: [16, 0, 0], 4.4: [0, 0, 0] } },
        cloak2: { scale: { 0: [1, 1, 1], 1.0: [0.96, 1.04, 0.96], 1.32: [1.1, 0.94, 1.1], 1.7: [1, 1, 1], 4.4: [1, 1, 1] } },
        cloak3: { scale: { 0: [1, 1, 1], 1.0: [0.95, 1.05, 0.95], 1.34: [1.16, 0.9, 1.16], 1.8: [1.03, 1, 1.03], 4.4: [1, 1, 1] } },
    }),
    mane({
        0: () => [[0, 0, 0], [0, 0, 0], [0, 0, 0]],
        1.0: s => [[0, 0, s * 40], [0, 0, s * 22], [0, 0, s * 18]],
        1.3: s => [[0, -s * 18, -s * 38], [0, 0, -s * 20], [0, 0, -s * 22]],
        2.55: s => [[0, -s * 12, -s * 30], [0, 0, -s * 14], [0, 0, -s * 14]],
        3.8: s => [[0, -s * 18, -s * 38], [0, 0, -s * 20], [0, 0, -s * 22]],
        4.4: () => [[0, 0, 0], [0, 0, 0], [0, 0, 0]],
    }));

// Release the Lurkers, 40 ticks, they crawl out at tick 24: lifts the bowl, throws her head back and flares the cloak.
animation('attack.summon', 2.0, false,
    bones(carry({ 0: 0, 0.7: -55, 1.4: -58, 2.0: 0 }, { 0: [0, 0, 0], 0.7: [55, 0, 0], 1.4: [58, 0, 0], 2.0: [0, 0, 0] })),
    bones({
        chest: { rotation: { 0: [0, 0, 0], 0.7: [-12, 0, 0], 1.4: [-14, 0, 0], 2.0: [0, 0, 0] } },
        head: { rotation: { 0: [0, 0, 0], 0.7: [-28, 0, 0], 1.0: [-30, 6, 0], 1.3: [-30, -6, 0], 2.0: [0, 0, 0] } },
        jaw: { rotation: { 0: [0, 0, 0], 0.7: [38, 0, 0], 1.4: [34, 0, 0], 2.0: [0, 0, 0] } },
        cloak1: { scale: { 0: [1, 1, 1], 0.9: [1.06, 1, 1.06], 1.2: [1.1, 1, 1.1], 2.0: [1, 1, 1] } },
        cloak2: { scale: { 0: [1, 1, 1], 0.9: [1.1, 1, 1.1], 1.2: [1.18, 0.97, 1.18], 2.0: [1, 1, 1] } },
        cloak3: { scale: { 0: [1, 1, 1], 0.9: [1.12, 1, 1.12], 1.2: [1.22, 0.95, 1.22], 2.0: [1, 1, 1] } },
    }),
    mane({
        0: () => [[0, 0, 0], [0, 0, 0], [0, 0, 0]],
        0.7: s => [[0, -s * 10, -s * 44], [0, 0, -s * 16], [0, 0, -s * 20]],
        1.05: s => [[0, -s * 16, -s * 38], [0, 0, -s * 26], [0, 0, -s * 10]],
        1.4: s => [[0, -s * 10, -s * 44], [0, 0, -s * 16], [0, 0, -s * 20]],
        2.0: () => [[0, 0, 0], [0, 0, 0], [0, 0, 0]],
    }));

// Stoke the Flame, 60 ticks, the flame flares at tick 40: lifts the bowl to her face, breathes into it, thrusts it up.
animation('attack.stoke', 3.0, false,
    bones(carry({ 0: 0, 0.7: -58, 1.9: -60, 2.2: -128, 2.5: -120, 3.0: 0 },
        { 0: [0, 0, 0], 0.7: [58, 0, 0], 1.9: [60, 0, 0], 2.2: [128, 0, 0], 2.5: [120, 0, 0], 3.0: [0, 0, 0] })),
    bones({
        chest: { rotation: { 0: [0, 0, 0], 0.7: [8, 0, 0], 1.9: [10, 0, 0], 2.2: [-14, 0, 0], 3.0: [0, 0, 0] } },
        head: { rotation: { 0: [0, 0, 0], 0.7: [22, 0, 0], 1.3: [26, 0, 0], 1.9: [22, 0, 0], 2.2: [-24, 0, 0], 3.0: [0, 0, 0] } },
        jaw: { rotation: { 0: [0, 0, 0], 0.8: [12, 0, 0], 1.3: [40, 0, 0], 1.9: [36, 0, 0], 2.2: [44, 0, 0], 2.6: [30, 0, 0], 3.0: [0, 0, 0] } },
        hat_mid: { rotation: { 0: [0, 0, 0], 0.7: [8, 0, 0], 2.25: [-14, 0, 0], 3.0: [0, 0, 0] } },
        hat_tip: { rotation: { 0: [0, 0, 0], 0.75: [12, 0, 0], 2.32: [-20, 0, 0], 3.0: [0, 0, 0] } },
        root: { position: { 0: [0, 0, 0], 1.9: [0, 0.5, 0], 2.2: [0, 3, 0], 2.6: [0, 2.4, 0], 3.0: [0, 0, 0] } },
    }),
    mane({
        0: () => [[0, 0, 0], [0, 0, 0], [0, 0, 0]],
        0.7: s => [[0, -s * 30, -s * 10], [0, -s * 16, 0], [0, -s * 12, 0]],
        1.3: s => [[0, -s * 36, -s * 4], [0, -s * 20, s * 6], [0, -s * 14, s * 8]],
        1.9: s => [[0, -s * 30, -s * 10], [0, -s * 16, 0], [0, -s * 12, 0]],
        2.2: s => [[0, 0, s * 46], [0, 0, s * 26], [0, 0, s * 22]],
        2.6: s => [[0, 0, s * 38], [0, 0, s * 30], [0, 0, s * 14]],
        3.0: () => [[0, 0, 0], [0, 0, 0], [0, 0, 0]],
    }));

// Smother, 50 ticks: hunches over the bowl and folds the mane arms around it until the light is gone.
animation('attack.smother', 2.5, false,
    bones(carry({ 0: 0, 0.6: -34, 2.0: -36, 2.5: 0 }, { 0: [0, 0, 0], 0.6: [34, 0, 0], 2.0: [36, 0, 0], 2.5: [0, 0, 0] })),
    bones({
        chest: { rotation: { 0: [0, 0, 0], 0.6: [16, 0, 0], 2.0: [18, 0, 0], 2.5: [0, 0, 0] } },
        hips: { rotation: { 0: [0, 0, 0], 0.6: [5, 0, 0], 2.0: [5, 0, 0], 2.5: [0, 0, 0] } },
        head: { rotation: { 0: [0, 0, 0], 0.6: [24, 0, 0], 2.0: [26, 0, 0], 2.5: [0, 0, 0] } },
        hat_mid: { rotation: { 0: [0, 0, 0], 0.65: [10, 0, 0], 2.0: [10, 0, 0], 2.5: [0, 0, 0] } },
        hat_tip: { rotation: { 0: [0, 0, 0], 0.7: [16, 0, 0], 2.0: [16, 0, 0], 2.5: [0, 0, 0] } },
        cloak1: { scale: { 0: [1, 1, 1], 0.6: [0.92, 1, 0.92], 2.0: [0.92, 1, 0.92], 2.5: [1, 1, 1] } },
        cloak2: { scale: { 0: [1, 1, 1], 0.6: [0.9, 1, 0.9], 2.0: [0.9, 1, 0.9], 2.5: [1, 1, 1] } },
    }),
    mane({
        0: () => [[0, 0, 0], [0, 0, 0], [0, 0, 0]],
        0.6: s => [[0, -s * 56, -s * 26], [0, -s * 24, -s * 10], [0, -s * 20, -s * 8]],
        2.0: s => [[0, -s * 60, -s * 28], [0, -s * 26, -s * 12], [0, -s * 22, -s * 10]],
        2.5: () => [[0, 0, 0], [0, 0, 0], [0, 0, 0]],
    }));

// Doused, 24 ticks: recoils from the water and shakes her head.
animation('misc.doused', 1.2, false,
    bones(carry({ 0: 0, 0.2: 10, 1.2: 0 }, { 0: [0, 0, 0], 0.2: [-16, 0, 8], 0.5: [10, 0, -6], 0.8: [-5, 0, 3], 1.2: [0, 0, 0] })),
    bones({
        chest: { rotation: { 0: [0, 0, 0], 0.2: [-16, 0, 0], 0.7: [-6, 0, 0], 1.2: [0, 0, 0] } },
        head: { rotation: { 0: [0, 0, 0], 0.2: [-18, 24, 0], 0.4: [-10, -24, 0], 0.6: [-6, 20, 0], 0.8: [0, -14, 0], 1.2: [0, 0, 0] } },
        jaw: { rotation: { 0: [0, 0, 0], 0.2: [36, 0, 0], 0.9: [20, 0, 0], 1.2: [0, 0, 0] } },
        hat_mid: { rotation: { 0: [0, 0, 0], 0.25: [-10, 0, 8], 0.5: [0, 0, -8], 1.2: [0, 0, 0] } },
        hat_tip: { rotation: { 0: [0, 0, 0], 0.3: [-14, 0, 12], 0.58: [0, 0, -12], 1.2: [0, 0, 0] } },
    }),
    mane({
        0: () => [[0, 0, 0], [0, 0, 0], [0, 0, 0]],
        0.2: s => [[0, s * 20, s * 30], [0, 0, s * 20], [0, 0, s * 16]],
        0.7: s => [[0, 0, -s * 14], [0, 0, -s * 10], [0, 0, -s * 8]],
        1.2: () => [[0, 0, 0], [0, 0, 0], [0, 0, 0]],
    }));

// Death, 60 ticks, held: she folds into her cloak, the hat sags and the bowl tips over.
animation('misc.death', 3.0, 'hold_on_last_frame',
    bones(carry({ 0: 0, 0.5: -20, 1.4: 6, 3.0: 10 },
        { 0: [0, 0, 0], 0.5: [20, 0, 0], 1.4: [-6, 0, 20], 2.2: [-10, 0, 64], 3.0: [-10, 0, 72] })),
    bones({
        root: { position: { 0: [0, 0, 0], 0.5: [0, 1.5, 0], 1.4: [0, -6, 0], 2.4: [0, -15, 0], 3.0: [0, -17, 0] } },
        hips: { rotation: { 0: [0, 0, 0], 1.4: [8, 0, 0], 3.0: [14, 0, 4] } },
        chest: { rotation: { 0: [0, 0, 0], 0.5: [-14, 0, 0], 1.4: [18, 0, 4], 2.4: [34, 0, 8], 3.0: [38, 0, 9] } },
        head: { rotation: { 0: [0, 0, 0], 0.5: [-24, 0, 0], 1.4: [16, 10, 0], 2.4: [34, 14, 6], 3.0: [38, 14, 8] } },
        jaw: { rotation: { 0: [0, 0, 0], 0.5: [40, 0, 0], 1.6: [30, 0, 0], 3.0: [14, 0, 0] } },
        hat_mid: { rotation: { 0: [0, 0, 0], 0.5: [-10, 0, 0], 1.6: [14, 0, -10], 3.0: [24, 0, -22] } },
        hat_tip: { rotation: { 0: [0, 0, 0], 0.6: [-14, 0, 0], 1.8: [18, 0, -16], 3.0: [30, 0, -30] } },
        hat_tip2: { rotation: { 0: [0, 0, 0], 0.7: [-16, 0, 0], 2.0: [20, 0, -20], 3.0: [34, 0, -36] } },
        cloak1: { scale: { 0: [1, 1, 1], 1.4: [1.05, 0.9, 1.05], 3.0: [1.12, 0.7, 1.12] } },
        cloak2: { scale: { 0: [1, 1, 1], 1.4: [1.08, 0.9, 1.08], 3.0: [1.2, 0.72, 1.2] } },
        cloak3: { scale: { 0: [1, 1, 1], 1.4: [1.08, 0.95, 1.08], 3.0: [1.22, 0.8, 1.22] } },
        lurker_right: gone, lurker_right_low: gone, lurker_left: gone,
    }),
    mane({
        0: () => [[0, 0, 0], [0, 0, 0], [0, 0, 0]],
        0.5: s => [[0, 0, s * 44], [0, 0, s * 24], [0, 0, s * 20]],
        1.6: s => [[0, -s * 10, -s * 30], [0, 0, -s * 22], [0, 0, -s * 20]],
        3.0: s => [[0, -s * 16, -s * 52], [0, 0, -s * 30], [0, 0, -s * 30]],
    }));

// A smooth key right after a violent move overshoots for as long as the next key is away. Repeating the impact pose
// a moment later keeps the slam from swinging the arms back through the body.
for (const channels of Object.values(animations['attack.slam'].bones))
    for (const [channel, keys] of Object.entries(channels)) if (keys['1.3']) {
        keys['1.37'] = keys['1.3'];
        channels[channel] = Object.fromEntries(Object.entries(keys).sort((a, b) => a[0] - b[0]));
    }

writeFileSync(out, JSON.stringify({ format_version: '1.8.0', animations }, null, '\t'));
console.log('wrote', out, Object.keys(animations).join(', '));
