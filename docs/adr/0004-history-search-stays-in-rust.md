# History search stays in Rust, not Blood

The owner prefers Blood where it works. A trial of the matching loop gave the same results in every random case, but took longer than Rust on four of six queries as ARM code, in versions 0.0.22 and 0.0.23. Blood also calls itself pre-alpha, and 0.0.22 could return silent wrong results in some nested loops. A complete port lives on the `blood-search` branch. The app moves to it only if it is equally right and no slower on a real phone.
