// One sync at a time. A sync asked for while one runs is not lost: the running sync goes round once more.
// round() returns false to stop (deleting, switching). done() runs once when the sync ends.
export function syncLoop(round: () => Promise<boolean>, done: () => Promise<void>) {
  let running = false;
  let again = false;
  return async function kick(): Promise<void> {
    if (running) { again = true; return; }
    running = true;
    try {
      do {
        again = false;
        // Each round catches its own error, so a sync asked for during a failed round still runs. A failed round
        // with no new ask leaves the rest waiting; the next write or signal change tries again.
        try {
          if (!(await round())) break;
        } catch { /* this round's changes stay waiting */ }
      } while (again);
    } finally {
      running = false;
      await done();
    }
  };
}
