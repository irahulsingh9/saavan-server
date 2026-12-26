FROM ghcr.io/ggml-org/llama.cpp:server

# Download a small model at build time (SmolLM2-360M, ~270MB quantized)
ADD https://huggingface.co/HuggingFaceTB/SmolLM2-360M-Instruct-GGUF/resolve/main/smollm2-360m-instruct-q4_k_m.gguf /models/model.gguf

EXPOSE 8080

# Run llama-server with the model
CMD ["-m", "/models/model.gguf", "--port", "8080", "--host", "0.0.0.0", "-c", "1024", "--threads", "1", "--alias", "saavan-ai"]