import { fromLocalInput, toLocalInput } from '../../../../lib/format.js'

/** react-hook-form default values for a test (new test when `test` is undefined). */
export const testDefaults = (test) => ({
  title: test?.summary.title ?? '',
  description: test?.description ?? '',
  durationMinutes: test?.summary.durationMinutes ?? 15,
  opensAt: toLocalInput(test?.summary.opensAt),
  closesAt: toLocalInput(test?.summary.closesAt),
  requiresLogin: test?.summary.requiresLogin ?? false,
  maxAttemptsPerTaker: test?.maxAttemptsPerTaker ?? 1,
  resultVisibility: test?.resultVisibility ?? 'SCORE_AND_ANSWERS',
  shuffleQuestions: test?.shuffleQuestions ?? false,
  shuffleChoices: test?.shuffleChoices ?? false,
  scorePolicy: test?.scorePolicy ?? 'HIGHEST',
})

/** Classes a test is given to (older tests only have classId). */
export const testClassIds = (test) =>
  test?.summary.classIds?.length ? test.summary.classIds : test?.summary.classId ? [test.summary.classId] : []

/** Form values → request body fields of POST/PUT /teacher/tests. */
export const testSettingsBody = (v, classIds) => ({
  title: v.title,
  description: v.description || null,
  classId: classIds[0] ?? null,
  classIds,
  durationMinutes: v.durationMinutes ? Number(v.durationMinutes) : null,
  opensAt: fromLocalInput(v.opensAt),
  closesAt: fromLocalInput(v.closesAt),
  requiresLogin: v.requiresLogin,
  maxAttemptsPerTaker: Number(v.maxAttemptsPerTaker),
  resultVisibility: v.resultVisibility,
  shuffleQuestions: v.shuffleQuestions,
  shuffleChoices: v.shuffleChoices,
  scorePolicy: v.scorePolicy,
})
