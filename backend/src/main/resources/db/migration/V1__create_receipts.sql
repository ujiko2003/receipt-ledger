-- 추출 기록: extract 가 성공할 때마다 한 줄. AI 가 뽑은 값과 사진 위치를 서버가 보관한다.
-- 저장 요청은 이 id 만 가리키고, AI 값은 클라이언트가 아니라 여기서 읽는다 (정확도 데이터로 쓰기 때문).
create table receipt_extractions (
    id                uuid primary key,
    -- RECEIPT_IMAGE_DIR 기준 상대 경로 (서버가 만든 이름)
    image_path        varchar(255) not null unique,
    image_type        varchar(10)  not null,
    ai_merchant       text,
    ai_purchased_date date,
    ai_total_amount   bigint,
    ai_category       varchar(20)  not null,
    model             varchar(100) not null,
    -- 재시도를 포함한 모든 호출의 합 (비용 추적용)
    input_tokens      bigint       not null,
    output_tokens     bigint       not null,
    created_at        timestamptz  not null
);

-- 영수증: 사람이 확인한 값(확정값). 추출 기록 하나에 영수증은 최대 하나.
create table receipts (
    id             bigint generated always as identity primary key,
    extraction_id  uuid         not null unique references receipt_extractions (id),
    merchant       text,
    purchased_date date         not null,
    total_amount   bigint       not null check (total_amount > 0),
    category       varchar(20)  not null check (category in
        ('FOOD', 'CAFE_SNACK', 'TRANSPORT', 'GROCERY_LIVING', 'SHOPPING', 'MEDICAL', 'CULTURE', 'ETC')),
    created_at     timestamptz  not null
);

-- 확정 품목. position 은 영수증에 적힌 순서 (0부터).
create table receipt_items (
    receipt_id bigint  not null references receipts (id),
    position   integer not null,
    name       text    not null,
    amount     bigint,
    primary key (receipt_id, position)
);
