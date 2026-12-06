FROM node:24.21.0-bookworm-slim@sha256:d6aa754f16b3197301076f047b5def2f02ea1dbbc2ca920407d46d7ec7f87b20
WORKDIR /app
RUN npm install --global npm@11.21.0 && chown node:node /app
COPY --chown=node:node package.json package-lock.json ./
USER node
RUN npm ci --engine-strict
COPY --chown=node:node vite.config.js eslint.config.js ./
COPY --chown=node:node frontend/ ./frontend/
EXPOSE 5173
CMD ["npm", "run", "dev", "--", "--host", "0.0.0.0", "--port", "5173", "--strictPort"]
