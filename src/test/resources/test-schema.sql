CREATE TABLE IF NOT EXISTS company_employee (
    id BIGINT NOT NULL AUTO_INCREMENT,
    employee_no VARCHAR(32) NOT NULL,
    name VARCHAR(64) NOT NULL,
    gender TINYINT NOT NULL,
    department VARCHAR(64) NOT NULL,
    position VARCHAR(64) NOT NULL,
    phone VARCHAR(20) NOT NULL,
    email VARCHAR(128) NOT NULL,
    hire_date DATE NOT NULL,
    salary DECIMAL(12,2) NOT NULL,
    status TINYINT NOT NULL,
    address VARCHAR(255) NOT NULL,
    remark VARCHAR(500),
    created_time DATETIME NOT NULL,
    updated_time DATETIME NOT NULL,
    PRIMARY KEY (id)
);
CREATE TABLE IF NOT EXISTS app_user (
    id BIGINT NOT NULL AUTO_INCREMENT,
    username VARCHAR(32) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    created_time DATETIME NOT NULL,
    updated_time DATETIME NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_app_user_username (username)
);
CREATE TABLE IF NOT EXISTS export_task (
    id VARCHAR(64) NOT NULL,
    owner_id BIGINT NOT NULL,
    export_code VARCHAR(128) NOT NULL,
    scene VARCHAR(64),
    status VARCHAR(32) NOT NULL,
    progress_percent INT NOT NULL DEFAULT 0,
    file_name VARCHAR(255),
    file_path VARCHAR(1024),
    file_size BIGINT,
    error_code VARCHAR(64),
    error_message VARCHAR(500),
    query_params TEXT,
    version INT NOT NULL DEFAULT 0,
    created_time DATETIME NOT NULL,
    updated_time DATETIME NOT NULL,
    finished_time DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT fk_export_task_owner FOREIGN KEY (owner_id) REFERENCES app_user (id)
);
