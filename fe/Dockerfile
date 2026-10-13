# syntax=docker/dockerfile:1
# EduScrib web image: static React build served by Caddy, which also proxies /api to the backend
# and obtains the HTTPS certificate. Build context: fe/   (docker build -t eduscrib-web fe)

FROM node:22-alpine AS build
WORKDIR /src
COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci
COPY . .
RUN npm run build

FROM caddy:2-alpine
COPY Caddyfile /etc/caddy/Caddyfile
COPY --from=build /src/dist /srv
EXPOSE 80 443
