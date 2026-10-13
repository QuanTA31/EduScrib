// Selection keys of the partition tree: 'all' (whole bank), 'unassigned' (not filed) or a partition id
export const ALL = 'all'
export const UNASSIGNED = 'unassigned'

/** Query params for the questions of a tree selection. */
export const selectionParams = (selected) =>
  selected === ALL ? {} : selected === UNASSIGNED ? { unassigned: true } : { partitionId: selected, includeChildren: true }
