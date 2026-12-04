import React from 'react';
import yourhubLogo from '../assets/yourhub-logo.jpg';
import './BrandLogo.css';

/**
 * Official YourHub 360 brand logo component.
 * Preserves the exact supplied logo asset and aspect ratio across
 * compact (header) and large (landing/auth/onboarding) presentations.
 */
export default function BrandLogo({ size = 'md', className = '' }) {
  return (
    <span className={`yh-brand-logo yh-brand-logo--${size} ${className}`.trim()}>
      <img
        src={yourhubLogo}
        alt="YourHub 360 — An Enterprise Platform"
        className="yh-brand-logo-img"
      />
    </span>
  );
}
