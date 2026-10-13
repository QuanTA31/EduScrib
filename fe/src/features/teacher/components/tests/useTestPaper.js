import { useState } from 'react'

export const DEFAULT_TOTAL = 10

/**
 * `total` split over `count` questions like the server: each gets total/count rounded down to 2 decimals and the last
 * one takes the remainder (10 over 3 = 3.33 + 3.33 + 3.34).
 */
export function distribute(count, total = DEFAULT_TOTAL) {
  if (!count) return []
  const each = Math.floor((total * 100) / count) / 100
  const last = Math.round((total - each * (count - 1)) * 100) / 100
  return [...Array(count - 1).fill(each), last]
}

const withEqualPoints = (items) => {
  const shares = distribute(items.length)
  return items.map((item, i) => ({ ...item, points: shares[i] }))
}

/**
 * Question list of a test being built: [{ question, points }]. While the teacher has not typed a point value, every
 * change shares 10 points equally; after a manual edit, new questions get the average of the others.
 */
export function useTestPaper(initialItems = [], initiallyCustom = false) {
  const [items, setItems] = useState(initialItems)
  const [custom, setCustom] = useState(initiallyCustom)

  const apply = (next) => setItems(custom ? next : withEqualPoints(next))

  const add = (questions) => {
    const known = new Set(items.map((i) => i.question.id))
    const fresh = questions.filter((q) => !known.has(q.id))
    if (!fresh.length) return 0
    const average = items.length ? items.reduce((s, i) => s + Number(i.points || 0), 0) / items.length : 1
    apply([...items, ...fresh.map((question) => ({ question, points: Math.round(average * 100) / 100 }))])
    return fresh.length
  }
  const remove = (questionId) => apply(items.filter((i) => i.question.id !== questionId))
  const clear = () => setItems([])
  const move = (index, delta) => {
    const next = [...items]
    const [item] = next.splice(index, 1)
    next.splice(index + delta, 0, item)
    setItems(next)
  }
  const setPoints = (index, value) => {
    setCustom(true)
    setItems(items.map((item, i) => (i === index ? { ...item, points: value } : item)))
  }
  const shareEqually = () => {
    setCustom(false)
    setItems(withEqualPoints(items))
  }
  const total = Math.round(items.reduce((s, i) => s + Number(i.points || 0), 0) * 100) / 100
  const missingAnswers = items.filter((i) => !i.question.hasAnswer).length
  const invalidPoints = items.some((i) => !(Number(i.points) > 0))

  return { items, add, remove, clear, move, setPoints, shareEqually, total, missingAnswers, invalidPoints, custom }
}

/** Items → request body items (points always sent so the order and values are exactly what the teacher sees). */
export const paperBody = (items) => items.map((i) => ({ questionId: i.question.id, points: Number(i.points) }))

/** Random rule rows of the picker → request rules (rows without partition or count are dropped). */
export const rulesBody = (rules) =>
  rules
    .filter((r) => r.partitionId && Number(r.questionCount) > 0)
    .map((r) => ({
      partitionId: Number(r.partitionId),
      includeChildren: r.includeChildren,
      difficultyLevel: r.difficultyLevel ? Number(r.difficultyLevel) : null,
      questionCount: Number(r.questionCount),
    }))

/** Saved rules of a test → picker rows (one empty row when none). */
export const ruleRows = (saved = []) =>
  saved.length
    ? saved.map((r) => ({
        partitionId: String(r.partitionId),
        difficultyLevel: r.difficultyLevel ? String(r.difficultyLevel) : '',
        questionCount: r.questionCount,
        includeChildren: r.includeChildren,
      }))
    : [{ partitionId: '', difficultyLevel: '', questionCount: 5, includeChildren: true }]
