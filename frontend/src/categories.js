import { CodeXml, Briefcase, GitBranch, Trophy, FlaskConical, GraduationCap, Link2, Mic, Layers } from 'lucide-react'

// Artwork indexes refer to the two-column categories.webp atlas.
export const categories = {
  HACKATHON: { label: 'Hackathon', title: 'Hackathons', art: 0, icon: CodeXml, color: 'text-orange-300', tiles: [7, 8, 15] },
  INTERNSHIP: { label: 'Internship', title: 'Internships', art: 1, icon: Briefcase, color: 'text-violet-300', tiles: [4, 1, 14] },
  OPEN_SOURCE: { label: 'Open Source', title: 'Open Source', art: 2, icon: GitBranch, color: 'text-emerald-300', tiles: [5, 10, 13] },
  COMPETITION: { label: 'Competition', title: 'Competitions', art: 3, icon: Trophy, color: 'text-yellow-300', tiles: [8, 3] },
  RESEARCH: { label: 'Research', title: 'Research', art: 4, icon: FlaskConical, color: 'text-cyan-300', tiles: [10, 4] },
  SCHOLARSHIP: { label: 'Scholarship', title: 'Scholarships', art: 5, icon: GraduationCap, color: 'text-pink-300', tiles: [0, 14] },
  FELLOWSHIP: { label: 'Fellowship', title: 'Fellowships', art: 6, icon: Link2, color: 'text-blue-300', tiles: [1, 13] },
  EVENT: { label: 'Tech Event', title: 'Tech Events', art: 7, icon: Mic, color: 'text-fuchsia-300', tiles: [3, 0, 11] },
  PROGRAM: { label: 'Program', title: 'Programs', icon: Layers, color: 'text-amber-300', tiles: [2, 9, 6] },
}

export const OPPORTUNITY_TYPES = Object.keys(categories)
export const primaryTypes = OPPORTUNITY_TYPES.filter((type) => categories[type].art != null)
