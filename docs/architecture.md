# Initial architecture

The React client sends a debounced exact-match request to the Spring Boot API. The controller validates the query parameter and delegates to the service. The repository uses Spring Data JPA's `existsByUsername` query against MySQL's unique B-tree index.

The database's `utf8mb4_0900_bin` collation keeps username equality case-sensitive. SQL initializes the schema and sample records; Hibernate validates the mapping at startup without changing the schema. `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` configure the connection. CORS is limited to the configured frontend origin.

Response timing uses `System.nanoTime()` around the repository existence lookup. It represents service-side lookup elapsed time, not the end-to-end browser request duration.

The 10-billion-row scale is a target for later measurement and design work. This initial scaffold provides no claim of tested capacity and adds no specialized data structure or distributed cache.
