FROM node:24-bookworm-slim@sha256:57701ab7c5e907b8a28c043c4ae5dad66156fc2016bc05602f07d688cf2c0202
WORKDIR /app
COPY package.json server.js adminProxy.js proxyOrigin.js ./
COPY dist/ ./dist/
COPY node_modules/ ./node_modules/
ENV NODE_ENV=production HOST=127.0.0.1 PORT=3000
USER 1000:1000
ENTRYPOINT ["node","--max-old-space-size=56","server.js"]
