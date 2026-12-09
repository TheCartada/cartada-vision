CREATE TABLE IF NOT EXISTS commits (
  repo    TEXT NOT NULL,
  sha     TEXT NOT NULL,
  author  TEXT NOT NULL,
  message TEXT NOT NULL,
  date    TEXT NOT NULL, -- ISO 8601 em UTC
  url     TEXT NOT NULL,
  branch  TEXT NOT NULL DEFAULT '',
  PRIMARY KEY (repo, sha)
);

CREATE INDEX IF NOT EXISTS commits_by_date ON commits (date DESC, sha DESC);

-- Cache: cada commit gasta no máximo uma chamada à Groq
CREATE TABLE IF NOT EXISTS summaries (
  repo       TEXT NOT NULL,
  sha        TEXT NOT NULL,
  summary    TEXT NOT NULL,
  created_at TEXT NOT NULL,
  PRIMARY KEY (repo, sha)
);

CREATE TABLE IF NOT EXISTS sites (
  id   INTEGER PRIMARY KEY AUTOINCREMENT,
  name TEXT NOT NULL,
  url  TEXT NOT NULL UNIQUE
);

CREATE TABLE IF NOT EXISTS meta (
  key   TEXT PRIMARY KEY,
  value TEXT NOT NULL
);

-- Última versão do Gist de freelas já avisada (uma linha só)
CREATE TABLE IF NOT EXISTS freelas_state (
  id         INTEGER PRIMARY KEY CHECK (id = 1),
  updated_at TEXT NOT NULL,
  item_ids   TEXT NOT NULL DEFAULT '[]'
);
