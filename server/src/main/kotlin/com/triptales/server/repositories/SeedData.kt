package com.triptales.server.repositories

import com.triptales.server.api.PlaceDto
import com.triptales.server.api.PostDto
import com.triptales.server.api.ReviewDto
import com.triptales.server.api.UserDto

object ServerSeedData {
    val categories = listOf(
        "Food",
        "Travel",
        "Nature",
        "Adventure",
        "Photography",
        "Culture",
        "Hidden Gems",
        "Art",
        "Shopping",
        "Nightlife",
        "History",
        "Relaxation"
    )

    private val now = 1764500000000L

    val users = listOf(
        UserDto(
            id = "user-alex",
            name = "Alex Rivera",
            username = "alex_explorer",
            email = "alex@triptales.local",
            bio = "Chasing golden hour trails, quiet espresso bars, and neighborhood street art.",
            avatarUrl = "https://images.unsplash.com/photo-1535713875002-d1d0cf377fde?w=300",
            homeCity = "San Francisco, CA",
            interests = listOf("Hidden Gems", "Photography", "Food", "Nature", "Culture"),
            createdAtEpochMs = now - 86_400_000L * 45
        ),
        UserDto(
            id = "user-maya",
            name = "Maya Lin",
            username = "maya_wanders",
            email = "maya@triptales.local",
            bio = "Urban sketcher documenting independent bookshops, coastal overlooks, and night markets.",
            avatarUrl = "https://images.unsplash.com/photo-1494790108377-be9c29b29330?w=300",
            homeCity = "San Francisco, CA",
            interests = listOf("Art", "Culture", "History", "Food", "Relaxation"),
            createdAtEpochMs = now - 86_400_000L * 60
        ),
        UserDto(
            id = "user-leo",
            name = "Leo Sato",
            username = "leo_trails",
            email = "leo@triptales.local",
            bio = "Weekend ridge hiker & ramen hunter mapping public viewpoints.",
            avatarUrl = "https://images.unsplash.com/photo-1507003211169-0a1dd7228f2d?w=300",
            homeCity = "Oakland, CA",
            interests = listOf("Adventure", "Nature", "Photography", "Travel"),
            createdAtEpochMs = now - 86_400_000L * 30
        )
    )

    val places = listOf(
        PlaceDto(
            id = "place-lands-end",
            name = "Lands End Labyrinth",
            category = "Hidden Gems",
            description = "Coastal stone labyrinth overlooking the Golden Gate Strait with rugged cypress trails.",
            address = "680 Point Lobos Ave, San Francisco, CA",
            latitude = 37.7879,
            longitude = -122.5051,
            imageUrl = "https://images.unsplash.com/photo-1501594907352-04cda38ebc29?w=800",
            source = "DEMO",
            averageRating = 4.8,
            reviewCount = 2
        ),
        PlaceDto(
            id = "place-ferry-building",
            name = "Ferry Building Marketplace",
            category = "Food",
            description = "Historic waterfront hall packed with artisan roasters, sourdough bakeries, and bay views.",
            address = "1 Ferry Building, San Francisco, CA",
            latitude = 37.7955,
            longitude = -122.3937,
            imageUrl = "https://images.unsplash.com/photo-1555396273-367ea4eb4db5?w=800",
            source = "DEMO",
            averageRating = 4.6,
            reviewCount = 1
        ),
        PlaceDto(
            id = "place-clarion-alley",
            name = "Clarion Alley Murals",
            category = "Art",
            description = "Community-curated Mission District alleyway covered in vibrant rotating murals.",
            address = "Clarion Alley, San Francisco, CA",
            latitude = 37.7630,
            longitude = -122.4212,
            imageUrl = "https://images.unsplash.com/photo-1518998053901-5348d3961a04?w=800",
            source = "DEMO",
            averageRating = 4.7,
            reviewCount = 1
        ),
        PlaceDto(
            id = "place-japanese-tea",
            name = "Japanese Tea Garden",
            category = "Relaxation",
            description = "Serene koi ponds, arched drum bridges, and matcha teahouse in Golden Gate Park.",
            address = "75 Hagiwara Tea Garden Dr, San Francisco, CA",
            latitude = 37.7701,
            longitude = -122.4702,
            imageUrl = "https://images.unsplash.com/photo-1528164344705-47542687000d?w=800",
            source = "DEMO",
            averageRating = 4.9,
            reviewCount = 1
        ),
        PlaceDto(
            id = "place-twin-peaks",
            name = "Twin Peaks Overlook",
            category = "Photography",
            description = "360-degree panoramic summit overlooking downtown, the Bay Bridge, and rolling fog.",
            address = "501 Twin Peaks Blvd, San Francisco, CA",
            latitude = 37.7544,
            longitude = -122.4477,
            imageUrl = "https://images.unsplash.com/photo-1449034446853-66c86144b0ad?w=800",
            source = "DEMO",
            averageRating = 4.8,
            reviewCount = 1
        ),
        PlaceDto(
            id = "place-city-lights",
            name = "City Lights Bookstore",
            category = "Culture",
            description = "Iconic independent North Beach landmark with three floors of poetry, travel, and history.",
            address = "261 Columbus Ave, San Francisco, CA",
            latitude = 37.7976,
            longitude = -122.4066,
            imageUrl = "https://images.unsplash.com/photo-1507842217343-583bb7270b66?w=800",
            source = "DEMO",
            averageRating = 4.9,
            reviewCount = 1
        )
    )

    val posts = listOf(
        PostDto(
            id = "post-1",
            authorId = "user-maya",
            authorName = "Maya Lin",
            authorUsername = "maya_wanders",
            authorAvatarUrl = "https://images.unsplash.com/photo-1494790108377-be9c29b29330?w=300",
            placeId = "place-lands-end",
            title = "Sunrise Fog Clearing Over Lands End Labyrinth",
            story = "Arrived at 6:40 AM before the coastal trail got busy. The cypress scent and the way the morning light hits the Golden Gate piers make this one of the quietest walks in the city. Bring a windbreaker even in summer!",
            category = "Hidden Gems",
            tags = listOf("sunrise", "coast", "trail", "golden-gate"),
            locationName = "Lands End, San Francisco",
            latitude = 37.7879,
            longitude = -122.5051,
            imageUrls = listOf("https://images.unsplash.com/photo-1501594907352-04cda38ebc29?w=900"),
            rating = 5,
            averageRating = 4.8,
            reviewCount = 2,
            likesCount = 42,
            createdAtEpochMs = now - 3_600_000L * 4,
            updatedAtEpochMs = now - 3_600_000L * 4
        ),
        PostDto(
            id = "post-2",
            authorId = "user-leo",
            authorName = "Leo Sato",
            authorUsername = "leo_trails",
            authorAvatarUrl = "https://images.unsplash.com/photo-1507003211169-0a1dd7228f2d?w=300",
            placeId = "place-ferry-building",
            title = "Saturday Farmers Market & Waterfront Espresso",
            story = "Grabbed stone-fruit galettes and single-origin pour-over right outside the Ferry Building arcade. Sitting by the pier watching the ferries dock is an unbeatable slow weekend ritual.",
            category = "Food",
            tags = listOf("coffee", "market", "waterfront", "brunch"),
            locationName = "Embarcadero, San Francisco",
            latitude = 37.7955,
            longitude = -122.3937,
            imageUrls = listOf("https://images.unsplash.com/photo-1555396273-367ea4eb4db5?w=900"),
            rating = 5,
            averageRating = 4.6,
            reviewCount = 1,
            likesCount = 31,
            createdAtEpochMs = now - 3_600_000L * 9,
            updatedAtEpochMs = now - 3_600_000L * 9
        ),
        PostDto(
            id = "post-3",
            authorId = "user-maya",
            authorName = "Maya Lin",
            authorUsername = "maya_wanders",
            authorAvatarUrl = "https://images.unsplash.com/photo-1494790108377-be9c29b29330?w=300",
            placeId = "place-clarion-alley",
            title = "Fresh Murals & Taco Walk in Clarion Alley",
            story = "Every few months new artists repaint sections of this narrow Mission corridor. Pair a 20-minute photo stroll here with elote or tacos two blocks east on 18th.",
            category = "Art",
            tags = listOf("street-art", "murals", "mission", "walking-tour"),
            locationName = "Mission District, San Francisco",
            latitude = 37.7630,
            longitude = -122.4212,
            imageUrls = listOf("https://images.unsplash.com/photo-1518998053901-5348d3961a04?w=900"),
            rating = 5,
            averageRating = 4.7,
            reviewCount = 1,
            likesCount = 27,
            createdAtEpochMs = now - 3_600_000L * 18,
            updatedAtEpochMs = now - 3_600_000L * 18
        ),
        PostDto(
            id = "post-4",
            authorId = "user-alex",
            authorName = "Alex Rivera",
            authorUsername = "alex_explorer",
            authorAvatarUrl = "https://images.unsplash.com/photo-1535713875002-d1d0cf377fde?w=300",
            placeId = "place-twin-peaks",
            title = "Blue Hour City Lights From Twin Peaks",
            story = "Set up a compact tripod just 15 minutes after sunset. Market Street lines up straight toward the Ferry Building clock tower while Karl the Fog rolls over Sutro Tower.",
            category = "Photography",
            tags = listOf("blue-hour", "skyline", "viewpoint", "tripod"),
            locationName = "Twin Peaks, San Francisco",
            latitude = 37.7544,
            longitude = -122.4477,
            imageUrls = listOf("https://images.unsplash.com/photo-1449034446853-66c86144b0ad?w=900"),
            rating = 5,
            averageRating = 4.8,
            reviewCount = 1,
            likesCount = 58,
            createdAtEpochMs = now - 3_600_000L * 26,
            updatedAtEpochMs = now - 3_600_000L * 26
        ),
        PostDto(
            id = "post-5",
            authorId = "user-leo",
            authorName = "Leo Sato",
            authorUsername = "leo_trails",
            authorAvatarUrl = "https://images.unsplash.com/photo-1507003211169-0a1dd7228f2d?w=300",
            placeId = "place-japanese-tea",
            title = "Quiet Matcha Break by the Pagoda",
            story = "If you visit right when the gates open, the koi pond reflections are crystal clear. Great reset spot halfway through a Golden Gate Park bike loop.",
            category = "Relaxation",
            tags = listOf("garden", "tea", "park", "mindful"),
            locationName = "Golden Gate Park, San Francisco",
            latitude = 37.7701,
            longitude = -122.4702,
            imageUrls = listOf("https://images.unsplash.com/photo-1528164344705-47542687000d?w=900"),
            rating = 5,
            averageRating = 4.9,
            reviewCount = 1,
            likesCount = 39,
            createdAtEpochMs = now - 3_600_000L * 34,
            updatedAtEpochMs = now - 3_600_000L * 34
        ),
        PostDto(
            id = "post-6",
            authorId = "user-maya",
            authorName = "Maya Lin",
            authorUsername = "maya_wanders",
            authorAvatarUrl = "https://images.unsplash.com/photo-1494790108377-be9c29b29330?w=300",
            placeId = "place-city-lights",
            title = "Late-Night Poetry Shelf at City Lights",
            story = "Wooden staircases, handwritten staff picks, and North Beach neon glowing outside. One of those places where an hour vanishes in ten minutes.",
            category = "Culture",
            tags = listOf("books", "history", "north-beach", "independent"),
            locationName = "North Beach, San Francisco",
            latitude = 37.7976,
            longitude = -122.4066,
            imageUrls = listOf("https://images.unsplash.com/photo-1507842217343-583bb7270b66?w=900"),
            rating = 5,
            averageRating = 4.9,
            reviewCount = 1,
            likesCount = 46,
            createdAtEpochMs = now - 3_600_000L * 48,
            updatedAtEpochMs = now - 3_600_000L * 48
        )
    )

    val reviews = listOf(
        ReviewDto(
            id = "rev-1",
            postId = "post-1",
            placeId = "place-lands-end",
            authorId = "user-leo",
            authorName = "Leo Sato",
            authorUsername = "leo_trails",
            authorAvatarUrl = "https://images.unsplash.com/photo-1507003211169-0a1dd7228f2d?w=300",
            rating = 5,
            comment = "Trail stairs down to the point are steep but totally worth it on a clear morning.",
            createdAtEpochMs = now - 3_600_000L * 3,
            updatedAtEpochMs = now - 3_600_000L * 3
        ),
        ReviewDto(
            id = "rev-2",
            postId = "post-1",
            placeId = "place-lands-end",
            authorId = "user-alex",
            authorName = "Alex Rivera",
            authorUsername = "alex_explorer",
            authorAvatarUrl = "https://images.unsplash.com/photo-1535713875002-d1d0cf377fde?w=300",
            rating = 5,
            comment = "Best vantage point for watching ships cross under the bridge.",
            createdAtEpochMs = now - 3_600_000L * 2,
            updatedAtEpochMs = now - 3_600_000L * 2
        ),
        ReviewDto(
            id = "rev-3",
            postId = "post-2",
            placeId = "place-ferry-building",
            authorId = "user-alex",
            authorName = "Alex Rivera",
            authorUsername = "alex_explorer",
            authorAvatarUrl = "https://images.unsplash.com/photo-1535713875002-d1d0cf377fde?w=300",
            rating = 5,
            comment = "Go before 10 AM if you want zero line at the bakery stall.",
            createdAtEpochMs = now - 3_600_000L * 6,
            updatedAtEpochMs = now - 3_600_000L * 6
        )
    )
}
