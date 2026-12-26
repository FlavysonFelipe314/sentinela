# Construa a partir da raiz do projeto: docker build -f servidor/Dockerfile .
FROM python:3.13-slim
WORKDIR /srv
COPY servidor/requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
COPY servidor/app.py .
COPY core/src/main/resources/sentinela/chat-system.txt core/src/main/resources/sentinela/chat-tools.json recursos/
USER nobody
ENV ATRAS_DE_PROXY=1 PYTHONDONTWRITEBYTECODE=1
EXPOSE 8787
HEALTHCHECK CMD python -c "import urllib.request as u; u.urlopen('http://127.0.0.1:8787/saude', timeout=3)"
CMD ["uvicorn", "app:app", "--host", "0.0.0.0", "--port", "8787", "--no-access-log"]
