# ADR 0007: Browser image export and nginx production boundary

Status: Accepted

PNG and SVG export capture the current React Flow viewport in the browser.
Browser controls, minimap, details, transient layout state, and warnings are
filtered out. Optional title and legend decorations are added only for the
capture. PNG supports white or transparent background and 1× or 2× scale.
SVG preserves the browser-rendered text inside its vector container.

Normalized JSON remains a backend export so it represents the filtered graph
contract rather than React Flow presentation state.

The production frontend is static content served by nginx. Nginx owns SPA
fallback, same-origin API proxying, compression, and browser security headers.
The Spring Boot backend owns configurable CORS, structured JSON logs, health
probes, safe archive parsing, and persistent catalog data. The backend runs as
an unprivileged container user.
