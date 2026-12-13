// Перемещает узел модалки в <body>, чтобы на неё не влияли
// transform/backdrop-filter родительских панелей (иначе клики не доходили).
export function portal(node) {
  if (typeof document === 'undefined') return {};

  const target = document.body;
  target.appendChild(node);

  return {
    destroy() {
      if (node.parentNode === target) target.removeChild(node);
    }
  };
}
