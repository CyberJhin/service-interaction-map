# ADR 0002: React Flow and ELK

Status: Accepted for future frontend stages

The frontend graph will use React Flow. Layered layout will use ELK in a Web
Worker, while radial layout will use a deterministic level-based algorithm.
No custom SVG graph engine will be introduced.
