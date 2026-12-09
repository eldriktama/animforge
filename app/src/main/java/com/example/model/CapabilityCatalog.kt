package com.example.model

data class CapabilityDepartment(
    val code: String,
    val title: String,
    val subtitle: String,
    val skills: List<String>
)

object CapabilityCatalog {
    val departments: List<CapabilityDepartment> = listOf(
        CapabilityDepartment(
            code = "A",
            title = "Character Design & Animation",
            subtitle = "Desain, Rigging, Akting Emosional, Lip Sync & Fisika Gerak",
            skills = listOf(
                "1. Character Design",
                "2. Character Consistency",
                "3. Character Turnaround",
                "4. Character Expression Sheet",
                "5. Character Acting & Emotion",
                "6. Body Language",
                "7. Facial Animation",
                "8. Lip Sync & Phoneme Matching",
                "9. Keyframe Animation",
                "10. In-between Animation",
                "11. Walk Cycle & Run Cycle",
                "12. Gesture & Pose Design",
                "13. Anticipation & Follow-through",
                "14. Squash & Stretch",
                "15. Weight, Balance & Momentum",
                "16. Motion Physics",
                "17. Secondary Animation",
                "18. Cloth & Hair Simulation",
                "19. Character Interaction",
                "20. Crowd Animation"
            )
        ),
        CapabilityDepartment(
            code = "B",
            title = "Cinematography & Camera",
            subtitle = "Komposisi, Lensa, Pergerakan Kamera, Blocking & Kontinuitas",
            skills = listOf(
                "1. Cinematography Direction",
                "2. Shot Composition",
                "3. Camera Angle",
                "4. Camera Movement",
                "5. Camera Lens & Perspective",
                "6. Close-up, Medium Shot & Wide Shot",
                "7. Tracking Shot",
                "8. Dolly, Pan, Tilt & Zoom",
                "9. Dynamic Camera Framing",
                "10. Screen Direction",
                "11. Visual Continuity",
                "12. Scene Staging",
                "13. Camera Blocking",
                "14. Depth of Field",
                "15. Cinematic Storytelling",
                "16. Camera Transition"
            )
        ),
        CapabilityDepartment(
            code = "C",
            title = "Audio Production & Sound Design",
            subtitle = "Foley, SFX Sinkron, Backsound, Audio Ducking & Spatial Mix",
            skills = listOf(
                "1. Sound Design",
                "2. SFX Library Management",
                "3. Sound Effects Generation",
                "4. Foley Artistry",
                "5. Footstep Synchronization",
                "6. Object Interaction Sounds",
                "7. Impact & Collision Sounds",
                "8. Environmental Ambience",
                "9. Background Music / Backsound",
                "10. Music Direction",
                "11. Voice-over Integration",
                "12. Dialogue Editing",
                "13. Audio Mixing",
                "14. Audio Mastering",
                "15. Audio Synchronization",
                "16. Audio Ducking",
                "17. Volume Automation",
                "18. Spatial Audio",
                "19. Soundscape Design",
                "20. Motion-to-Sound Synchronization"
            )
        ),
        CapabilityDepartment(
            code = "D",
            title = "Visual Design & Color",
            subtitle = "Color Script, Grading, Pencahayaan, Tipografi Kinetik & Subtitle",
            skills = listOf(
                "1. Color Palette Design",
                "2. Color Theory",
                "3. Color Scripting",
                "4. Color Grading",
                "5. Color Correction",
                "6. Lighting Design",
                "7. Shadow & Highlight",
                "8. Mood & Atmosphere",
                "9. Visual Storytelling",
                "10. Art Direction",
                "11. Typography Design",
                "12. Kinetic Typography",
                "13. Subtitle Styling",
                "14. Subtitle Synchronization",
                "15. Title Design",
                "16. Motion Graphics",
                "17. Visual Hierarchy",
                "18. Composition & Framing",
                "19. Texture Design",
                "20. Visual Consistency"
            )
        ),
        CapabilityDepartment(
            code = "E",
            title = "Visual Effects & VFX",
            subtitle = "Partikel, Speed Lines, Impact Frames, Screen Shake & Parallax",
            skills = listOf(
                "1. Particle Effects",
                "2. Explosion Effects",
                "3. Smoke & Fire Simulation",
                "4. Water & Liquid Effects",
                "5. Magic & Energy Effects",
                "6. Speed Lines",
                "7. Motion Blur",
                "8. Impact Frames",
                "9. Screen Shake",
                "10. Glow & Lighting Effects",
                "11. Dynamic Transitions",
                "12. Compositing",
                "13. Depth & Parallax",
                "14. Weather Effects",
                "15. Debris & Destruction Effects",
                "16. Dust & Environmental Particles",
                "17. Camera Effects",
                "18. Background Effects",
                "19. Stylized VFX",
                "20. VFX Timing & Synchronization"
            )
        ),
        CapabilityDepartment(
            code = "F",
            title = "Storytelling & Video Editing",
            subtitle = "Naskah, Hook, Animatic, Ritme Editing & Narasi Berkelanjutan",
            skills = listOf(
                "1. Scriptwriting",
                "2. Story Development",
                "3. Story Structure",
                "4. Hook Development",
                "5. Audience Retention",
                "6. Storyboarding",
                "7. Animatic Production",
                "8. Scene Direction",
                "9. Shot Sequencing",
                "10. Pacing & Timing",
                "11. Editing Rhythm",
                "12. Scene Transitions",
                "13. Subtitle Timing",
                "14. Dialogue Flow",
                "15. Emotional Storytelling",
                "16. Visual Comedy",
                "17. Dramatic Timing",
                "18. Social Media Storytelling",
                "19. Call-to-Action Design",
                "20. Narrative Continuity"
            )
        ),
        CapabilityDepartment(
            code = "G",
            title = "Technical Animation Production",
            subtitle = "Pipeline 2D/3D, Rigging, Compositing, QC, FPS & Format Browser",
            skills = listOf(
                "1. 2D Animation Pipeline",
                "2. 3D Animation Pipeline",
                "3. Character Rigging",
                "4. 2D Puppet Rigging",
                "5. 3D Modeling",
                "6. Texturing & Materials",
                "7. Rendering",
                "8. Scene Management",
                "9. Asset Management",
                "10. Animation Workflow",
                "11. Compositing Pipeline",
                "12. Rendering Optimization",
                "13. Quality Control",
                "14. Video Export Optimization",
                "15. Format Delivery",
                "16. Version Control",
                "17. Production Coordination",
                "18. Frame Rate Management",
                "19. Resolution & Aspect Ratio",
                "20. Project File Management"
            )
        ),
        CapabilityDepartment(
            code = "H",
            title = "Additional Specialist Skills",
            subtitle = "18 Direktur & Spesialis AI Otomatis Penjaga Kualitas Produksi",
            skills = listOf(
                "1. Character Acting Director",
                "2. Motion-to-Sound Synchronization Director",
                "3. Cinematic Camera Director",
                "4. Secondary Animation Specialist",
                "5. Animation Quality Control Supervisor",
                "6. Foley Artist",
                "7. Environmental Animation Specialist",
                "8. Color Script & Mood Director",
                "9. Dialogue & Lip Sync Director",
                "10. Audio Mixing & Mastering Engineer",
                "11. Visual Continuity Supervisor",
                "12. Motion Graphics & Typography Specialist",
                "13. Dynamic VFX Director",
                "14. Scene Composition & Staging Specialist",
                "15. Animation Pipeline Coordinator",
                "16. Subtitle & Accessibility Specialist",
                "17. Render Optimization Specialist",
                "18. Asset & Version Management Specialist"
            )
        )
    )

    val totalSkillCount: Int = departments.sumOf { it.skills.size }
}
