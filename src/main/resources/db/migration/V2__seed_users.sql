-- V2: DEMO CREDENTIALS ONLY. Do not use these accounts in any real environment.
-- All three accounts have the password: Password123!
-- The hashes are BCrypt (strength 10), generated with Spring Security's BCryptPasswordEncoder.

INSERT INTO users (id, full_name, email, password_hash, role) VALUES
    ('00000000-0000-0000-0000-000000000001', 'Demo Employee',
     'employee@example.com',
     '$2a$10$iNFZ0J5dYGgbYTsIXNft3.knPVMAlbkmBWHQid2KNmnHvOvzA4kei',
     'EMPLOYEE'),
    ('00000000-0000-0000-0000-000000000002', 'Demo Team Approver',
     'team.approver@example.com',
     '$2a$10$znwWtY9pKF88nYbhjAoHcONtzdAyt33DZPt.Z2G3AYu5HPSrQIJu6',
     'TEAM_APPROVER'),
    ('00000000-0000-0000-0000-000000000003', 'Demo Senior Approver',
     'senior.approver@example.com',
     '$2a$10$q24zul/Tx2KvhXnOtuV8zu35KqK.4XX5fCwMmcH1yQ8z46UOBaceS',
     'SENIOR_APPROVER');
