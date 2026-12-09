# --- build stage -------------------------------------------------------------
FROM node:26-alpine AS build
WORKDIR /app

# Install dependencies first so source-only changes reuse the cached layer.
COPY package.json package-lock.json ./
RUN npm ci

COPY . .
RUN npm run build

# --- runtime stage -----------------------------------------------------------
FROM nginx:1.29-alpine

COPY --from=build /app/dist /usr/share/nginx/html
COPY nginx.conf /etc/nginx/conf.d/default.conf

EXPOSE 80

# "localhost" resolves to ::1 first inside the container, but nginx only
# listens on IPv4, so the probe would get connection-refused against a
# perfectly healthy server. Probe the IPv4 loopback explicitly.
HEALTHCHECK --interval=10s --timeout=5s --start-period=10s --retries=5 \
    CMD wget -qO- http://127.0.0.1/ >/dev/null || exit 1

CMD ["nginx", "-g", "daemon off;"]
