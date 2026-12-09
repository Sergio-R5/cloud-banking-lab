FROM python:3.12-slim
WORKDIR /app
RUN pip install --no-cache-dir "fastapi==0.115.6" "uvicorn[standard]==0.32.1" "psycopg[binary,pool]==3.2.3"
COPY app.py .
RUN useradd --system --no-create-home app
USER app
ENV WORKERS=2
# 2 workers (procesos) para aprovechar la CPU asignada; el GIL impide paralelismo real con hilos
CMD ["sh", "-c", "uvicorn app:app --host 0.0.0.0 --port 8000 --workers ${WORKERS} --log-level warning"]
