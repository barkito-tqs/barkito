# syntax=docker/dockerfile:1

FROM node:25-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci
COPY . .
# US-16: the Stripe publishable key is built into the bundle; empty means FAKE mode only
ARG VITE_STRIPE_PUBLISHABLE_KEY=
ENV VITE_STRIPE_PUBLISHABLE_KEY=$VITE_STRIPE_PUBLISHABLE_KEY
# Keycloak base URL built into the bundle; empty means the local one (http://localhost:8180/auth)
ARG VITE_KEYCLOAK_URL=
ENV VITE_KEYCLOAK_URL=$VITE_KEYCLOAK_URL
RUN npm run build

# Mainline nginx (1.31): the stable branch had CRITICAL CVEs with no fixed image yet (Q6, Trivy).
FROM nginxinc/nginx-unprivileged:1.31-alpine
# The base image is rebuilt only every few weeks; this takes the Alpine security fixes released
# since. Back to the base image's unprivileged user afterwards.
USER root
RUN apk upgrade --no-cache
USER 101
# Owned by the nginx user: the deployment environment replaces it at start-up from a template
# (docker-compose.deploy.yml), and the image's entrypoint needs to be able to write it.
COPY --chown=nginx:nginx nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 8080
