// Shared, read-mostly runtime state. main.js writes it once per tick BEFORE world.update().
// Use state.time (simulation seconds) for any time-driven effect - never performance.now()/Date.now().

export const state = {
  time: 0, // simulation seconds
  frame: 0,
  seed: 1,
  quality: 'high',
  traveller: { x: 0, y: 0, z: 0, dirX: 0, dirZ: -1, speed: 0 },
  // The camera's screen-right direction on XZ.
  view: { rightX: 1, rightZ: 0 },
};
