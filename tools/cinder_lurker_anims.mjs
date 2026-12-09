// Generates the Cinder Lurker's GeckoLib animations.
// Run: node tools/cinder_lurker_anims.mjs
// Bedrock animation space: rotation X negative lifts a hanging limb forward and leans an upright part back.
import { writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';

const out = join(dirname(fileURLToPath(import.meta.url)), '..', 'src', 'main', 'resources', 'assets', 'echelon-core',
    'geckolib', 'animations', 'entity', 'cinder_lurker.animation.json');

const r = v => Math.round(v * 100) / 100;
function bones(spec) {
    const result = {};
    for (const [bone, channels] of Object.entries(spec)) {
        result[bone] = {};
        for (const [channel, keys] of Object.entries(channels)) {
            result[bone][channel] = {};
            for (const [time, value] of Object.entries(keys).sort((a, b) => a[0] - b[0]))
                result[bone][channel][Number(time).toFixed(2).replace(/0$/, '').replace(/\.$/, '.0')] =
                    { post: value.map(r), lerp_mode: 'catmullrom' };
        }
    }
    return result;
}

const animations = {
    'misc.idle': {
        loop: true, animation_length: 2, bones: bones({
            chest: { rotation: { 0: [0, 0, 0], 1: [3, 0, 0], 2: [0, 0, 0] } },
            head: { rotation: { 0: [0, 0, 0], 0.5: [0, 14, 4], 1.2: [0, -12, -3], 2: [0, 0, 0] } },
            jaw: { rotation: { 0: [0, 0, 0], 1: [12, 0, 0], 2: [0, 0, 0] } },
            arm_upper_right: { rotation: { 0: [0, 0, 0], 1: [4, 0, 3], 2: [0, 0, 0] } },
            arm_upper_left: { rotation: { 0: [0, 0, 0], 1: [4, 0, -3], 2: [0, 0, 0] } },
            hand_right: { rotation: { 0: [0, 0, 0], 0.4: [-14, 0, 0], 0.8: [0, 0, 0], 2: [0, 0, 0] } },
        }),
    },
    // A fast, low scuttle: 0.5 s per stride.
    'move.walk': {
        loop: true, animation_length: 0.5, bones: bones({
            root: { position: { 0: [0, 0, 0], 0.125: [0, 0.7, 0], 0.25: [0, 0, 0], 0.375: [0, 0.7, 0], 0.5: [0, 0, 0] } },
            chest: { rotation: { 0: [10, 6, 0], 0.25: [10, -6, 0], 0.5: [10, 6, 0] } },
            head: { rotation: { 0: [-8, -4, 0], 0.25: [-8, 4, 0], 0.5: [-8, -4, 0] } },
            leg_upper_right: { rotation: { 0: [-38, 0, 0], 0.25: [34, 0, 0], 0.5: [-38, 0, 0] } },
            leg_upper_left: { rotation: { 0: [34, 0, 0], 0.25: [-38, 0, 0], 0.5: [34, 0, 0] } },
            leg_lower_right: { rotation: { 0: [10, 0, 0], 0.12: [38, 0, 0], 0.25: [0, 0, 0], 0.5: [10, 0, 0] } },
            leg_lower_left: { rotation: { 0: [0, 0, 0], 0.25: [10, 0, 0], 0.37: [38, 0, 0], 0.5: [0, 0, 0] } },
            arm_upper_right: { rotation: { 0: [30, 0, 0], 0.25: [-44, 0, 0], 0.5: [30, 0, 0] } },
            arm_upper_left: { rotation: { 0: [-44, 0, 0], 0.25: [30, 0, 0], 0.5: [-44, 0, 0] } },
            arm_lower_right: { rotation: { 0: [-10, 0, 0], 0.25: [-34, 0, 0], 0.5: [-10, 0, 0] } },
            arm_lower_left: { rotation: { 0: [-34, 0, 0], 0.25: [-10, 0, 0], 0.5: [-34, 0, 0] } },
        }),
    },
    // Both claws up, then raked down across the target: 10 ticks, lands around tick 5.
    'attack.claw': {
        animation_length: 0.5, bones: bones({
            chest: { rotation: { 0: [0, 0, 0], 0.15: [-16, 0, 0], 0.28: [22, 0, 0], 0.5: [0, 0, 0] } },
            head: { rotation: { 0: [0, 0, 0], 0.15: [-14, 0, 0], 0.28: [10, 0, 0], 0.5: [0, 0, 0] } },
            jaw: { rotation: { 0: [0, 0, 0], 0.15: [34, 0, 0], 0.35: [20, 0, 0], 0.5: [0, 0, 0] } },
            arm_upper_right: { rotation: { 0: [0, 0, 0], 0.15: [-130, 0, 14], 0.28: [-30, 0, -10], 0.5: [0, 0, 0] } },
            arm_upper_left: { rotation: { 0: [0, 0, 0], 0.15: [-130, 0, -14], 0.28: [-30, 0, 10], 0.5: [0, 0, 0] } },
            arm_lower_right: { rotation: { 0: [0, 0, 0], 0.15: [-30, 0, 0], 0.28: [10, 0, 0], 0.5: [0, 0, 0] } },
            arm_lower_left: { rotation: { 0: [0, 0, 0], 0.15: [-30, 0, 0], 0.28: [10, 0, 0], 0.5: [0, 0, 0] } },
        }),
    },
    // Crawls out from under the cloak: rises out of the ground, low, then straightens. 16 ticks.
    'misc.spawn': {
        animation_length: 0.8, bones: bones({
            root: { position: { 0: [0, -17, 0], 0.4: [0, -5, 0], 0.65: [0, 0.6, 0], 0.8: [0, 0, 0] } },
            chest: { rotation: { 0: [40, 0, 0], 0.4: [30, 0, 0], 0.8: [0, 0, 0] } },
            head: { rotation: { 0: [-30, 0, 0], 0.4: [-24, 16, 0], 0.6: [-10, -16, 0], 0.8: [0, 0, 0] } },
            jaw: { rotation: { 0: [0, 0, 0], 0.5: [30, 0, 0], 0.8: [0, 0, 0] } },
            arm_upper_right: { rotation: { 0: [-120, 0, 20], 0.4: [-80, 0, 10], 0.8: [0, 0, 0] } },
            arm_upper_left: { rotation: { 0: [-120, 0, -20], 0.4: [-80, 0, -10], 0.8: [0, 0, 0] } },
        }),
    },
};

writeFileSync(out, JSON.stringify({ format_version: '1.8.0', animations }, null, '\t'));
console.log('wrote', out, Object.keys(animations).join(', '));
