import http from 'k6/http';
import { check, fail } from 'k6';

// 실험 03. MySQL PK 단건 조회 Baseline
// 사용: k6 run --vus 10 --duration 30s -e RECORD_ID=<TSID> 02-mysql-pk-baseline.js
const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const RECORD_ID = __ENV.RECORD_ID;

export const options = {
    vus: 1,
    duration: '30s',

    summaryTrendStats: [
        'avg',
        'min',
        'med',
        'max',
        'p(90)',
        'p(95)',
        'p(99)',
        'p(99.9)',
    ],
};

export function setup() {
    if (!RECORD_ID) {
        fail('RECORD_ID 환경 변수가 필요합니다.');
    }
}

export default function () {
    const res = http.get(`${BASE_URL}/records/${RECORD_ID}`, {
        tags: { name: 'GET /records/{id}' },
    });

    check(res, {
        'status is 200': (r) => r.status === 200,
        'id matches': (r) => {
            try {
                return r.json('id') === RECORD_ID;
            } catch (e) {
                return false;
            }
        },
    });
}
