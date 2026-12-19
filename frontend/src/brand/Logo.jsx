import BrandMark from './BrandMark';

// Yazı logosu: simge + "NeuralID". Ekran okuyucu ve testler yalnızca "NeuralID" metnini görür.
function Logo({ as: Tag = 'span', className = '' }) {
  return (
    <Tag className={`brand ${className}`.trim()}>
      <BrandMark />
      <span className="brand-wordmark">Neural<span className="brand-wordmark-id">ID</span></span>
    </Tag>
  );
}

export default Logo;
