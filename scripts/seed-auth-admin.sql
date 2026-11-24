-- Manual seed script for auth admin user (PostgreSQL)
-- Usage: run manually in dev/test after applying the consentidos-migrations repository.
-- Replace placeholders before execution.

DO $$
DECLARE
    v_person_id BIGINT;
    v_user_id UUID := '11111111-1111-1111-1111-111111111111';
    v_google_sub TEXT := 'REPLACE_ME_GOOGLE_SUB';
    v_email TEXT := 'REPLACE_ME_EMAIL@example.com';
BEGIN
    IF v_google_sub LIKE 'REPLACE_ME_%' OR v_email LIKE 'REPLACE_ME_%' THEN
        RAISE EXCEPTION 'Seed aborted: replace placeholders v_google_sub and v_email before running.';
    END IF;

    IF EXISTS (SELECT 1 FROM auth_users WHERE google_sub = v_google_sub) THEN
        RAISE EXCEPTION 'Seed aborted: google_sub already exists in auth_users.';
    END IF;

    IF EXISTS (SELECT 1 FROM auth_users WHERE email = v_email) THEN
        RAISE EXCEPTION 'Seed aborted: email already exists in auth_users.';
    END IF;

    INSERT INTO persons (
        nombres,
        apellidos,
        sexo,
        fecha_nacimiento,
        ciudad
    ) VALUES (
        'Auth',
        'Admin',
        'M',
        TIMESTAMP '1990-01-01 00:00:00',
        'Asuncion'
    )
    RETURNING id INTO v_person_id;

    INSERT INTO auth_users (
        id,
        person_id,
        google_sub,
        email,
        display_name,
        active,
        created_at,
        updated_at,
        last_login_at
    ) VALUES (
        v_user_id,
        v_person_id,
        v_google_sub,
        v_email,
        'Auth Admin Seed',
        TRUE,
        NOW(),
        NOW(),
        NULL
    );
END $$;

