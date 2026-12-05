INSERT INTO tenants (id, code, name) VALUES
                                         ('11111111-1111-1111-1111-111111111111', 'tenant-a', 'Tenant A'),
                                         ('22222222-2222-2222-2222-222222222222', 'tenant-b', 'Tenant B');

INSERT INTO accounts (id, tenant_id, account_number, customer_name, status) VALUES
                                                                                ('a1000000-0000-0000-0000-000000000001', '11111111-1111-1111-1111-111111111111', '1001001', 'Jane Mwangi',  'ACTIVE'),
                                                                                ('a1000000-0000-0000-0000-000000000002', '11111111-1111-1111-1111-111111111111', '1001002', 'Brian Kamau',  'ACTIVE'),
                                                                                ('b1000000-0000-0000-0000-000000000001', '22222222-2222-2222-2222-222222222222', '2001001', 'Peter Otieno', 'ACTIVE');

INSERT INTO mock_payments (id, tenant_id, account_number, reference, status, amount, token) VALUES
                                                                                                (gen_random_uuid(), '11111111-1111-1111-1111-111111111111', '1001001', 'PAY-APPLIED-OK',      'APPLIED',  1500.00, 'TKN-8841-2207'),
                                                                                                (gen_random_uuid(), '11111111-1111-1111-1111-111111111111', '1001001', 'PAY-APPLIED-NOTOKEN', 'APPLIED',  2300.00, NULL),
                                                                                                (gen_random_uuid(), '11111111-1111-1111-1111-111111111111', '1001001', 'PAY-PENDING-01',      'PENDING',   800.00, NULL),
                                                                                                (gen_random_uuid(), '11111111-1111-1111-1111-111111111111', '1001001', 'PAY-REVERSED-01',     'REVERSED', 1200.00, NULL),
                                                                                                (gen_random_uuid(), '22222222-2222-2222-2222-222222222222', '2001001', 'PAY-APPLIED-OK',      'APPLIED',  1500.00, 'TKN-5530-9914'),
                                                                                                (gen_random_uuid(), '22222222-2222-2222-2222-222222222222', '2001001', 'PAY-REVERSED-01',     'REVERSED',  900.00, NULL);