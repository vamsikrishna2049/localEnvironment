-- LOCAL DOCKER COMPOSE DEVELOPMENT ONLY (never used in dev/qa/prod AWS environments)
CREATE ROLE inventory_svc_user LOGIN PASSWORD 'local-dev-inv-password';
CREATE ROLE order_svc_user     LOGIN PASSWORD 'local-dev-ord-password';

CREATE SCHEMA IF NOT EXISTS inventory AUTHORIZATION inventory_svc_user;
CREATE SCHEMA IF NOT EXISTS orders    AUTHORIZATION order_svc_user;

REVOKE ALL ON SCHEMA public FROM PUBLIC;
GRANT USAGE, CREATE ON SCHEMA inventory TO inventory_svc_user;
GRANT USAGE, CREATE ON SCHEMA orders    TO order_svc_user;
