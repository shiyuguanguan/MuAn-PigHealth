import axios from "axios";

const service = axios.create({
    // 开发环境统一走 Vite 代理，避免浏览器直接跨域访问后端
    baseURL: '/api',
    timeout: 500000,
    withCredentials: true
});

service.interceptors.request.use(
    config => {
        const token = localStorage.getItem('token');
        if (token) {
            config.headers['satoken'] = token;
        }
        return config;
    },
    err => Promise.reject(err)
);

service.interceptors.response.use(
    res => res.data,
    err => {
        console.error('请求失败', err.response?.data || err.message);
        if (err.response?.status === 401) {
            localStorage.clear();
            location.replace('/login');
        }
        return Promise.reject(err);
    }
);

export default service;
