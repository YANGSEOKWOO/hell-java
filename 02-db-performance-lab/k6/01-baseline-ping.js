import http from 'k6/http';
import { check } from 'k6';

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

export default function () {
    const res = http.get(
        'http://localhost:8080/records/ping'
    );

    check(res, {
        'status is 200': (r) => r.status === 200,
    });
}
