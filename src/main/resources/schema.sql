-- Enable PGVector extension
CREATE EXTENSION IF NOT EXISTS vector;

-- Spring AI PGVector auto-creates the vector_store table,
-- but you can pre-create it for custom configuration:
CREATE TABLE IF NOT EXISTS vector_store (
    id UUID DEFAULT gen_random_uuid() PRIMARY KEY,
    content TEXT,
    metadata JSONB,
    embedding vector(1024)
);

-- HNSW index for fast approximate nearest neighbor search
CREATE INDEX IF NOT EXISTS vector_store_embedding_idx
    ON vector_store USING hnsw (embedding vector_cosine_ops)
    WITH (m = 16, ef_construction = 64);
