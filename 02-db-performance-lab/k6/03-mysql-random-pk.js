import http from 'k6/http';
import { check, fail } from 'k6';
import { SharedArray } from 'k6/data';

// 실험 04~08. PK 조회 (랜덤 또는 동일 PK)
// 사용: k6 run --vus 10 --duration 30s -e ID_FILE=<ids.json> -e MODE=random|same 03-mysql-random-pk.js
// ID 목록은 seed 42로 섞어 둔 고정 파일이에요. 각 VU는 서로 다른 오프셋에서 순서대로 읽어요.
const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const MODE = __ENV.MODE || 'random';

const ids = new SharedArray('ids', function () {
    if (!__ENV.ID_FILE) {
        fail('ID_FILE 환경 변수가 필요합니다.');
    }
    return JSON.parse(open(__ENV.ID_FILE));
});

export const options = {
    vus: 1,
    duration: '30s',
    summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)', 'p(99.9)'],
};

export default function () {
    const id = MODE === 'same'
        ? ids[0]
        : ids[((__VU - 1) * 7919 + __ITER) % ids.length];

    const res = http.get(`${BASE_URL}/records/${id}`, {
        tags: { name: 'GET /records/{id}' },
    });

    check(res, {
        'status is 200': (r) => r.status === 200,
        'id matches': (r) => {
            try {
                return r.json('id') === id;
            } catch (e) {
                return false;
            }
        },
    });
}
