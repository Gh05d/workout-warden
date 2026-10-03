// One-shot generator: RN seeds (src/seeds) → Kotlin seed sources + parity fixture.
// Run from the repo root:  node_modules/.bin/tsx kotlin/scripts/gen-seeds.ts
//      Check only (no writes):  node_modules/.bin/tsx kotlin/scripts/gen-seeds.ts --check
// Until the Phase 6 cutover the RN seeds are production data: change src/seeds, re-run
// this script, commit both. RnSeedsInSyncTest runs --check against the live RN seeds
// and fails if they diverge. Phase 6 deletes this script, the fixture, SeedParityTest
// and RnSeedsInSyncTest; the Kotlin files become the source of truth.
import {existsSync, mkdirSync, readFileSync, writeFileSync} from 'node:fs';
import {dirname, resolve} from 'node:path';
import {EXERCISES, PLANS, SEED_REVISION} from '../../src/seeds';
import type {ExercisePrescription, PlanSeed} from '../../src/common/types';

if (!existsSync('kotlin/settings.gradle.kts')) {
  throw new Error('run from the repo root');
}
const SRC = resolve('kotlin/app/src/main/java/com/workoutwarden/seeds');
const FIXTURE = resolve('kotlin/app/src/test/resources/seeds/rn-seeds.json');

const PLAN_FILES: Record<string, [file: string, val: string, from: string]> = {
  surf: ['Surf.kt', 'SURF', 'src/seeds/plans/surf.ts'],
  'surf-2': ['Surf2.kt', 'SURF2', 'src/seeds/plans/surf-2.ts'],
  strength: ['Strength.kt', 'STRENGTH', 'src/seeds/plans/strength.ts'],
};

const header = (from: string) =>
  `// GENERATED from ${from} by kotlin/scripts/gen-seeds.ts — do not edit by hand until\n` +
  `// the Phase 6 cutover: change the RN seed, re-run the script (RnSeedsInSyncTest guards parity).\n` +
  `// After the cutover this file is the source of truth. Rationale comments: see the RN file.\n`;

// Kotlin string literal: JSON escaping + "$" (string templates).
const kstr = (s: string) => JSON.stringify(s).replace(/\$/g, '\\$');

const CHECK = process.argv.includes('--check');
const outputs = new Map<string, string>();

function write(path: string, text: string) {
  outputs.set(path, text);
}

function prescription(p: ExercisePrescription, slugWidth: number): string {
  const head = `${kstr(p.exercise_slug)},`.padEnd(slugWidth + 2);
  const rest = [`orderIndex = ${p.order_index}`, `prescribedSets = ${p.prescribed_sets}`];
  if (p.prescribed_reps !== undefined) rest.push(`prescribedReps = ${p.prescribed_reps}`);
  if (p.prescribed_seconds !== undefined) rest.push(`prescribedSeconds = ${p.prescribed_seconds}`);
  if (p.per_side) rest.push('perSide = true');
  if (p.as_maximum) rest.push('asMaximum = true');
  if (p.circuit_index !== undefined) rest.push(`circuitIndex = ${p.circuit_index}`);
  if (p.circuit_rounds !== undefined) rest.push(`circuitRounds = ${p.circuit_rounds}`);
  if (p.hint !== undefined) rest.push(`hint = ${kstr(p.hint)}`);
  return `ExercisePrescription(${head}${rest.join(', ')})`;
}

function planFile(p: PlanSeed, valName: string, from: string): string {
  const width = Math.max(...p.session_templates.flatMap(t => t.exercises.map(e => kstr(e.exercise_slug).length)));
  const templates = p.session_templates
    .map(
      t =>
        `        SessionTemplateSeed(\n` +
        `            slug = ${kstr(t.slug)},\n` +
        `            name = ${kstr(t.name)},\n` +
        `            exercises = listOf(\n` +
        t.exercises.map(e => `                ${prescription(e, width)},`).join('\n') +
        `\n            ),\n        ),`,
    )
    .join('\n');
  const days = p.days
    .map(
      d =>
        `        PlanDaySeed(dayIndex = ${d.day_index}, sessionTemplateSlug = ${kstr(d.session_template_slug)}` +
        (d.weekday_label !== undefined ? `, weekdayLabel = ${kstr(d.weekday_label)}` : '') +
        `),`,
    )
    .join('\n');
  return (
    `${header(from)}\npackage com.workoutwarden.seeds.plans\n\n` +
    `import com.workoutwarden.seeds.ExercisePrescription\n` +
    `import com.workoutwarden.seeds.PlanDaySeed\n` +
    `import com.workoutwarden.seeds.PlanSeed\n` +
    `import com.workoutwarden.seeds.SessionTemplateSeed\n\n` +
    `val ${valName} = PlanSeed(\n` +
    `    slug = ${kstr(p.slug)},\n` +
    `    name = ${kstr(p.name)},\n` +
    (p.description !== undefined ? `    description = ${kstr(p.description)},\n` : '') +
    `    sessionTemplates = listOf(\n${templates}\n    ),\n` +
    `    days = listOf(\n${days}\n    ),\n)\n`
  );
}

const exerciseEntries = EXERCISES.map(e => {
  const fields = [`slug = ${kstr(e.slug)}`, `name = ${kstr(e.name)}`];
  if (e.video !== undefined) fields.push(`video = ${kstr(e.video)}`);
  if (e.description !== undefined) fields.push(`description = ${kstr(e.description)}`);
  return `    ExerciseSeed(\n${fields.map(f => `        ${f},`).join('\n')}\n    ),`;
}).join('\n');
write(
  `${SRC}/Exercises.kt`,
  `${header('src/seeds/exercises.ts')}\npackage com.workoutwarden.seeds\n\n` +
    `/** Exercise catalogue — upserted by slug on every start (grows, never shrinks). */\n` +
    `val EXERCISES: List<ExerciseSeed> = listOf(\n${exerciseEntries}\n)\n`,
);

for (const p of PLANS) {
  const target = PLAN_FILES[p.slug];
  if (!target) throw new Error(`no Kotlin file mapped for plan '${p.slug}'`);
  const [file, val, from] = target;
  write(`${SRC}/plans/${file}`, planFile(p, val, from));
}

write(FIXTURE, JSON.stringify({seedRevision: SEED_REVISION, exercises: EXERCISES, plans: PLANS}, null, 2) + '\n');

if (CHECK) {
  const drift = [...outputs].filter(([path, text]) => !existsSync(path) || readFileSync(path, 'utf8') !== text).map(([path]) => path);
  if (drift.length > 0) {
    console.log('seeds OUT OF SYNC with src/seeds — re-run without --check and commit:');
    drift.forEach(path => console.log('  ' + path));
    process.exit(1);
  }
  console.log('seeds in sync');
} else {
  for (const [path, text] of outputs) {
    mkdirSync(dirname(path), {recursive: true});
    writeFileSync(path, text);
    console.log('wrote', path);
  }
}
