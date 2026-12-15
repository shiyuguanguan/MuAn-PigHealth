import axios from 'axios';

const articleTypeRequest = axios.create({
  baseURL: 'http://localhost:19999',
  timeout: 60000,
  withCredentials: true
});

articleTypeRequest.interceptors.request.use(
  (config) => {
    const token = localStorage.getItem('token');
    if (token) {
      config.headers.satoken = token;
    }
    return config;
  },
  (error) => Promise.reject(error)
);

articleTypeRequest.interceptors.response.use(
  (response) => response.data,
  (error) => {
    if (error.response?.status === 401) {
      localStorage.clear();
      location.replace('/login');
    }
    return Promise.reject(error);
  }
);

export function articleTypesAdd(params) {
  return articleTypeRequest.post('/articleTypes/articleTypesAdd', params);
}

export function articleTypesDelete(id) {
  return articleTypeRequest.delete(`/articleTypes/articleTypesDelete?id=${id}`);
}

export function articleTypesListDelete(ids) {
  return articleTypeRequest.delete(`/articleTypes/articleTypesListDelete?ids=${ids}`);
}

export function articleTypesPage(params) {
  return articleTypeRequest.post('/articleTypes/articleTypesPage', params);
}

export function articleTypesUpdate(params) {
  return articleTypeRequest.put('/articleTypes/articleTypesUpdate', params);
}

export function getarticleTypesInfo(id) {
  return articleTypeRequest.get(`/articleTypes/getInfo?id=${id}`);
}
