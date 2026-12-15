import axios from 'axios';

const articleRequest = axios.create({
  baseURL: 'http://localhost:19999',
  timeout: 60000,
  withCredentials: true
});

articleRequest.interceptors.request.use(
  (config) => {
    const token = localStorage.getItem('token');
    if (token) {
      config.headers.satoken = token;
    }
    return config;
  },
  (error) => Promise.reject(error)
);

articleRequest.interceptors.response.use(
  (response) => response.data,
  (error) => {
    if (error.response?.status === 401) {
      localStorage.clear();
      location.replace('/login');
    }
    return Promise.reject(error);
  }
);

export function articlesAdd(params) {
  return articleRequest.post('/articles/articlesAdd', params);
}

export function articlesDelete(id) {
  return articleRequest.delete(`/articles/articlesDelete?id=${id}`);
}

export function articlesListDelete(ids) {
  return articleRequest.delete(`/articles/articlesListDelete?ids=${ids}`);
}

export function articlesPage(params) {
  return articleRequest.post('/articles/articlesPage', params);
}

export function articlesUpdate(params) {
  return articleRequest.put('/articles/articlesUpdate', params);
}

export function getArticleInfo(id) {
  return articleRequest.get(`/articles/getInfo?id=${id}`);
}
