import { get, post, put, del } from '@/utils/request'

/** X1 GET /demo/product/page — 商品分页（F-63） */
export function pageProduct(params, config) {
  return get('/demo/product/page', params, config)
}

/** X2 GET /demo/product/{productId} — 商品详情 */
export function getProduct(productId) {
  return get(`/demo/product/${productId}`)
}

/** X3 POST /demo/product — 新增商品 */
export function createProduct(data) {
  return post('/demo/product', data)
}

/** X4 PUT /demo/product — 编辑商品 */
export function updateProduct(data) {
  return put('/demo/product', data)
}

/** X5 DELETE /demo/product/{productId} — 删除商品 */
export function removeProduct(productId) {
  return del(`/demo/product/${productId}`)
}
