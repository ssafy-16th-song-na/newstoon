// Only "pnpm dev:feed" supplies sample articles and local accounts.
export const demo = import.meta.env.DEV && import.meta.env.NEWSTOON_DEMO === true;
export const {
  INITIAL_TOONS = [],
  INITIAL_COMMENTS = {},
  INITIAL_NOTIFICATIONS = [],
} = demo ? await import("../mocks/reader.js") : {};
